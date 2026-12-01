#!/usr/bin/env node
// Checks code against the mechanical rules in claude-kit/principles/code-principles.md: no else, no nesting, no wrapped lines, no long chains, no Impl classes.
// Hook mode (no arguments): reads the Claude Code hook payload from stdin and checks the file that was just edited. Exit code 2 sends the findings back to Claude.
// CLI mode: node claude-kit/hooks/check-principles.mjs <file or folder> [...] prints the findings and exits with 1 if there are any.
// It strips strings and comments first, then checks line by line. It's a heuristic: it catches the common cases, it doesn't parse the language.

import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { extname, join, resolve } from 'node:path';

const CODE_EXTENSIONS = new Set(['.java', '.ts', '.js', '.mjs']);
const TEMPLATE_EXTENSIONS = new Set(['.html']);
const SKIPPED_FOLDERS = new Set(['node_modules', 'target', 'build', 'dist', 'out', 'coverage', '.angular', '.git', '.mvn', '.gradle']);
const REGEX_START_AFTER = new Set(['(', ',', '=', ':', '[', '!', '&', '|', '?', '{', '}', ';']);
const MAX_CHAINED_CALLS = 3;
const MAX_FINDINGS_SHOWN = 30;

const ELSE_WORD = /\belse\b/;
const TEMPLATE_ELSE = /@else\b/;
const IMPL_CLASS = /\bclass\s+\w+Impl\b/;
const CONTROL_HEADER = /^((else\s+)?(if|for|while|switch)\b.*\)|else|do)$/;
const CHAINED_CALL_AFTER = /^\s*\.\s*[A-Za-z_$][\w$]*\s*(<[^<>]*>)?\s*\(/;
const WRAPPED_START = /^(\.(?!\.\.)|&&|\|\||\?|:|\+(?!\+))/;
const WRAPPED_END = /(&&|\|\||[^=!<>]=|=>|->|[^+]\+|\?)$/;
const STRING_END = /("""|`)$/;
const KEYWORD_BEFORE_REGEX = /\b(return|typeof|case)\s*$/;

const MESSAGES = {
    noElse: 'No else. Use an early return, continue, or a switch.',
    templateElse: 'No @else. Use a second @if with the opposite condition, or move the logic into the component.',
    impl: 'No Impl classes. Use a plain class, and only add an interface when there are two real implementations.',
    nesting: 'Nested block. Use an early return or continue, or move the inner part into its own method.',
    wrapped: 'Wrapped line. Keep the whole statement on one line, however long.',
};

const READERS = {
    code: readCode,
    lineComment: readLineComment,
    blockComment: readBlockComment,
    textBlock: readTextBlock,
    regex: readRegex,
    doubleQuote: scanner => readQuoted(scanner, '"'),
    singleQuote: scanner => readQuoted(scanner, "'"),
    backtick: scanner => readQuoted(scanner, '`'),
};

await main(process.argv.slice(2));

async function main(args) {
    if (args.length > 0) return runCli(args);
    await runHook();
}

async function runHook() {
    const payload = parseJson(await readStdin());
    const editedPath = payload.tool_input?.file_path;
    if (!editedPath) return;
    const filePath = resolve(payload.cwd ?? '.', editedPath);
    if (!existsSync(filePath)) return;
    if (!isCheckable(filePath)) return;
    const findings = checkFile(filePath);
    if (findings.length === 0) return;
    process.stderr.write(`Code principles check found ${findings.length} issue(s). Rules: claude-kit/principles/code-principles.md\n`);
    process.stderr.write(formatFindings(filePath, findings));
    process.stderr.write('Fix these now, before moving on.\n');
    process.exitCode = 2;
}

function runCli(paths) {
    const files = paths.flatMap(path => collectFiles(path)).filter(isCheckable);
    let total = 0;
    for (const file of files) {
        const findings = checkFile(file);
        total += findings.length;
        if (findings.length > 0) process.stdout.write(formatFindings(file, findings));
    }
    process.stdout.write(`Checked ${files.length} file(s): ${total} finding(s).\n`);
    if (total > 0) process.exitCode = 1;
}

function checkFile(filePath) {
    if (isInSkippedFolder(filePath)) return [];
    const source = readFileSync(filePath, 'utf8').replace(/\r/g, '');
    if (TEMPLATE_EXTENSIONS.has(extname(filePath))) return checkTemplate(source);
    return checkCode(source);
}

function checkTemplate(source) {
    const findings = [];
    source.split('\n').forEach((line, index) => {
        if (!TEMPLATE_ELSE.test(line)) return;
        findings.push(finding(index + 1, 'no-else', MESSAGES.templateElse));
    });
    return findings;
}

function checkCode(source) {
    const lines = stripStringsAndComments(source).split('\n');
    const state = { stack: [], insideWrap: false };
    return lines.flatMap((line, index) => checkLine(line, index + 1, state));
}

function checkLine(line, lineNumber, state) {
    const code = line.trim();
    const findings = [];
    const chainedCalls = longestChain(code);
    if (ELSE_WORD.test(code)) findings.push(finding(lineNumber, 'no-else', MESSAGES.noElse));
    if (IMPL_CLASS.test(code)) findings.push(finding(lineNumber, 'no-impl', MESSAGES.impl));
    if (chainedCalls > MAX_CHAINED_CALLS) findings.push(finding(lineNumber, 'long-chain', `Chain of ${chainedCalls + 1} calls. Past three steps, use a plain loop or named variables.`));
    if (trackBrackets(line, state)) findings.push(finding(lineNumber, 'nesting', MESSAGES.nesting));
    const wrapped = isWrapped(code, state);
    if (wrapped && !state.insideWrap) findings.push(finding(lineNumber, 'wrapped-line', MESSAGES.wrapped));
    state.insideWrap = wrapped && !code.endsWith(';');
    return findings;
}

// Counts the longest chain of calls on one level. Calls nested inside arguments, like status().isOk() inside andExpect(...), count towards their own level, not the outer chain.
function longestChain(code) {
    const chains = [0];
    let longest = 0;
    for (let column = 0; column < code.length; column++) {
        const char = code[column];
        if (char === '(') chains.push(0);
        if (char === ',' || char === ';') chains[chains.length - 1] = 0;
        if (char !== ')') continue;
        chains.pop();
        if (chains.length === 0) chains.push(0);
        if (!CHAINED_CALL_AFTER.test(code.slice(column + 1))) continue;
        chains[chains.length - 1] += 1;
        longest = Math.max(longest, chains[chains.length - 1]);
    }
    return longest;
}

// Keeps a stack of open brackets across lines. A "{" that directly follows an if/for/while/switch header, else or do is a control block. A control block inside another control block is nesting.
function trackBrackets(line, state) {
    let nested = false;
    let segmentStart = 0;
    for (let column = 0; column < line.length; column++) {
        const char = line[column];
        if (char === '(' || char === '[') state.stack.push({ char, control: false });
        if (char === ')' || char === ']' || char === '}') state.stack.pop();
        if (char === '}' || (char === ';' && innermostBracket(state) !== '(')) segmentStart = column + 1;
        if (char !== '{') continue;
        const control = CONTROL_HEADER.test(line.slice(segmentStart, column).trim());
        if (control && insideControlBlock(state)) nested = true;
        state.stack.push({ char, control });
        segmentStart = column + 1;
    }
    return nested;
}

function isWrapped(code, state) {
    if (code === '') return false;
    if (STRING_END.test(code)) return false;
    if (WRAPPED_START.test(code)) return true;
    if (WRAPPED_END.test(code)) return true;
    return innermostBracket(state) === '(';
}

function innermostBracket(state) {
    return state.stack.at(-1)?.char;
}

function insideControlBlock(state) {
    return state.stack.some(entry => entry.control);
}

// Replaces the contents of strings, comments and regex literals with spaces, keeping line breaks, so brackets and keywords inside them are ignored.
function stripStringsAndComments(source) {
    const scanner = { source, index: 0, state: 'code', lastCodeChar: ';', inCharClass: false, output: [] };
    while (scanner.index < source.length) READERS[scanner.state](scanner);
    return scanner.output.join('');
}

function readCode(scanner) {
    const { source, index } = scanner;
    const char = source[index];
    if (source.startsWith('//', index)) return enter(scanner, 'lineComment', '  ');
    if (source.startsWith('/*', index)) return enter(scanner, 'blockComment', '  ');
    if (source.startsWith('"""', index)) return enter(scanner, 'textBlock', '"""');
    if (char === '"') return enter(scanner, 'doubleQuote', char);
    if (char === "'") return enter(scanner, 'singleQuote', char);
    if (char === '`') return enter(scanner, 'backtick', char);
    if (char === '/' && startsRegex(scanner)) return enter(scanner, 'regex', char);
    if (char.trim() !== '') scanner.lastCodeChar = char;
    emit(scanner, char);
}

function readLineComment(scanner) {
    const char = scanner.source[scanner.index];
    if (char === '\n') return leave(scanner, char);
    emit(scanner, ' ');
}

function readBlockComment(scanner) {
    if (scanner.source.startsWith('*/', scanner.index)) return leave(scanner, '  ');
    emit(scanner, blank(scanner.source[scanner.index]));
}

function readTextBlock(scanner) {
    if (scanner.source.startsWith('"""', scanner.index)) return leave(scanner, '"""');
    emit(scanner, blank(scanner.source[scanner.index]));
}

function readQuoted(scanner, quote) {
    const char = scanner.source[scanner.index];
    if (char === '\\') return emit(scanner, ' ' + blank(scanner.source[scanner.index + 1] ?? ' '));
    if (char === quote) return leave(scanner, quote);
    if (char === '\n' && quote !== '`') return leave(scanner, char);
    emit(scanner, blank(char));
}

function readRegex(scanner) {
    const char = scanner.source[scanner.index];
    if (char === '\\') return emit(scanner, ' ' + blank(scanner.source[scanner.index + 1] ?? ' '));
    if (char === '[') scanner.inCharClass = true;
    if (char === ']') scanner.inCharClass = false;
    if (char === '/' && !scanner.inCharClass) return leave(scanner, '/');
    if (char === '\n') return leave(scanner, char);
    emit(scanner, blank(char));
}

function startsRegex(scanner) {
    if (REGEX_START_AFTER.has(scanner.lastCodeChar)) return true;
    const recent = scanner.output.slice(-12).join('');
    return KEYWORD_BEFORE_REGEX.test(recent);
}

function enter(scanner, state, text) {
    scanner.state = state;
    emit(scanner, text);
}

function leave(scanner, text) {
    scanner.state = 'code';
    scanner.inCharClass = false;
    if (text.trim() !== '') scanner.lastCodeChar = text.trim().slice(-1);
    emit(scanner, text);
}

function emit(scanner, text) {
    scanner.output.push(text);
    scanner.index += text.length;
}

function blank(char) {
    return char === '\n' ? '\n' : ' ';
}

function finding(line, rule, message) {
    return { line, rule, message };
}

function formatFindings(filePath, findings) {
    const shown = findings.slice(0, MAX_FINDINGS_SHOWN).map(item => `${filePath}:${item.line}  [${item.rule}]  ${item.message}`);
    const hidden = findings.length - shown.length;
    if (hidden > 0) shown.push(`...and ${hidden} more in ${filePath}`);
    return shown.join('\n') + '\n';
}

function collectFiles(path) {
    if (!existsSync(path)) return [];
    if (statSync(path).isFile()) return [path];
    const files = [];
    for (const entry of readdirSync(path)) {
        if (SKIPPED_FOLDERS.has(entry)) continue;
        files.push(...collectFiles(join(path, entry)));
    }
    return files;
}

function isCheckable(filePath) {
    const extension = extname(filePath);
    return CODE_EXTENSIONS.has(extension) || TEMPLATE_EXTENSIONS.has(extension);
}

function isInSkippedFolder(filePath) {
    return filePath.split(/[\\/]/).some(part => SKIPPED_FOLDERS.has(part));
}

function parseJson(text) {
    try {
        return JSON.parse(text);
    } catch {
        return {};
    }
}

async function readStdin() {
    let text = '';
    for await (const chunk of process.stdin) text += chunk;
    return text;
}

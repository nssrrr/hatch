// Deploys the current working tree to the staging server, then waits until every part of Hatch reports UP.
// From the project root: node infra/deploy.mjs
// It sends the files git knows about, committed or not, but never ignored ones like the SSH key or .env files.
// The server builds the images itself (infra/staging/remote-deploy.sh), so there's no registry and nothing has to be committed first.

import { execFileSync, spawn } from 'node:child_process';
import { existsSync } from 'node:fs';

const SERVER = 'claude@62.83.135.66';
const SSH_KEY = 'claude-kit/ssh/keys/claude_ed25519.pem';
const SITE = 'https://62-83-135-66.sslip.io';
const SIGN_IN_SITE = 'https://auth.62-83-135-66.sslip.io';
const PARTS = ['gateway', 'platform', 'connector', 'engine', 'inbox'];
const READY_TIMEOUT_MS = 5 * 60 * 1000;
const CHECK_EVERY_MS = 5000;
const REMOTE_COMMAND = 'rm -rf ~/hatch/app && mkdir -p ~/hatch/app && tar -xzf - -C ~/hatch/app && bash ~/hatch/app/infra/staging/remote-deploy.sh';

await main();

async function main() {
    const files = filesToDeploy();
    console.log(`==> Sending ${files.length} files to ${SERVER}`);
    await sendAndBuild(files);
    console.log(`==> Waiting for every part to report UP at ${SITE}`);
    await waitUntilUp();
    console.log(`==> Deployed: ${SITE}/status`);
}

function filesToDeploy() {
    const listed = execFileSync('git', ['ls-files', '--cached', '--others', '--exclude-standard'], { encoding: 'utf8' }).split('\n');
    return listed.filter((file) => file !== '' && existsSync(file));
}

// tar on this machine streams straight into tar on the server, over SSH
function sendAndBuild(files) {
    const tar = spawn('tar', ['-czf', '-', '-T', '-'], { stdio: ['pipe', 'pipe', 'inherit'] });
    const ssh = spawn('ssh', ['-i', SSH_KEY, '-o', 'BatchMode=yes', SERVER, REMOTE_COMMAND], { stdio: ['pipe', 'inherit', 'inherit'] });
    tar.stdout.pipe(ssh.stdin);
    tar.stdin.end(files.join('\n') + '\n');
    return new Promise((resolve, reject) => {
        ssh.on('exit', (code) => {
            if (code === 0) return resolve();
            reject(new Error(`Deploy failed on the server (exit code ${code})`));
        });
    });
}

async function waitUntilUp() {
    const deadline = Date.now() + READY_TIMEOUT_MS;
    while (Date.now() < deadline) {
        const states = await Promise.all([...PARTS.map(checkPart), checkKeycloak()]);
        console.log(`    ${states.join('   ')}`);
        if (states.every((state) => state.endsWith(': UP'))) return;
        await sleep(CHECK_EVERY_MS);
    }
    throw new Error('Not every part came up in time. On the server: cd ~/hatch/app/infra && docker compose -f docker-compose.yml -f docker-compose.staging.yml --profile apps logs');
}

async function checkPart(part) {
    const response = await fetch(`${SITE}/api/status/${part}`, { signal: AbortSignal.timeout(4000) }).catch(() => null);
    if (!response) return `${part}: unreachable`;
    const health = await response.json().catch(() => ({ status: `HTTP ${response.status}` }));
    return `${part}: ${health.status}`;
}

// Keycloak counts as UP when its realm answers over HTTPS and names its public address as the issuer
async function checkKeycloak() {
    const response = await fetch(`${SIGN_IN_SITE}/realms/hatch/.well-known/openid-configuration`, { signal: AbortSignal.timeout(4000) }).catch(() => null);
    if (!response) return 'keycloak: unreachable';
    if (!response.ok) return `keycloak: HTTP ${response.status}`;
    const discovery = await response.json();
    if (discovery.issuer !== `${SIGN_IN_SITE}/realms/hatch`) return `keycloak: wrong issuer ${discovery.issuer}`;
    return 'keycloak: UP';
}

function sleep(ms) {
    return new Promise((resolve) => setTimeout(resolve, ms));
}

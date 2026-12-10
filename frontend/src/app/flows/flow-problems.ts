import { FlowProblem } from './flow.models';

// What a refused Publish said, sorted for the screen: each step's messages for its card and the inspector, and the
// messages about the bot as a whole for the banner. Pure functions, like flow-graph.ts.

export const NO_PROBLEMS: readonly string[] = [];

export function problemsByNode(problems: FlowProblem[]): ReadonlyMap<string, readonly string[]> {
  const byNode = new Map<string, string[]>();
  for (const problem of problems) {
    if (problem.nodeId === null) continue;
    const messages = byNode.get(problem.nodeId) ?? [];
    byNode.set(problem.nodeId, [...messages, problem.message]);
  }
  return byNode;
}

export function problemsOfTheBot(problems: FlowProblem[]): string[] {
  const messages: string[] = [];
  for (const problem of problems) {
    if (problem.nodeId === null) messages.push(problem.message);
  }
  return messages;
}

// Once a step changes, its old problems may be fixed: Publish checks it again anyway
export function withoutProblemsOf(problems: FlowProblem[], nodeIds: string[]): FlowProblem[] {
  return problems.filter((problem) => problem.nodeId === null || !nodeIds.includes(problem.nodeId));
}

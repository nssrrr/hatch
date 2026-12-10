import { addNode, connect, fitView, edgePathsOf, keptValues, keptVariables, moveNode, newNode, outputAnchor, removeEdge, removeNode, toCanvas, zoomAt } from './flow-graph';
import { FlowDefinition, FlowNode } from './flow.models';

const TRIGGER: FlowNode = { id: 'trigger', type: 'trigger', position: { x: 0, y: 0 }, keywords: [{ text: 'hi', match: 'EXACT' }] };
const GREETING: FlowNode = { id: 'greeting', type: 'sendMessage', position: { x: 400, y: 0 }, text: 'Hi!' };
const HOURS: FlowNode = { id: 'hours', type: 'sendMessage', position: { x: 400, y: 200 }, text: 'We open at 8.' };
const GUESTS: FlowNode = { id: 'guests', type: 'askQuestion', position: { x: 400, y: 400 }, text: 'How many of you?', variable: 'guests' };

function question(id: string, variable: string): FlowNode {
  return { id, type: 'askQuestion', position: { x: 0, y: 0 }, text: 'Hm?', variable };
}

function flowOf(...nodes: FlowNode[]): FlowDefinition {
  return { nodes, edges: [] };
}

describe('flow-graph', () => {
  it('joins an output to the next step', () => {
    const joined = connect(flowOf(TRIGGER, GREETING), 'trigger', 'next', 'greeting');
    expect(joined.edges).toEqual([expect.objectContaining({ from: 'trigger', port: 'next', to: 'greeting' })]);
  });

  it('keeps one line per output, so joining it again points it somewhere else', () => {
    const first = connect(flowOf(TRIGGER, GREETING, HOURS), 'trigger', 'next', 'greeting');
    const second = connect(first, 'trigger', 'next', 'hours');
    expect(second.edges.map((edge) => edge.to)).toEqual(['hours']);
  });

  it('never joins a step to itself, into the trigger, or from a port the step lacks', () => {
    const flow = flowOf(TRIGGER, GREETING);
    expect(connect(flow, 'greeting', 'next', 'greeting')).toBe(flow);
    expect(connect(flow, 'greeting', 'next', 'trigger')).toBe(flow);
    expect(connect(flow, 'trigger', 'yes', 'greeting')).toBe(flow);
  });

  it('takes a step’s lines with it when the step is removed', () => {
    const joined = connect(connect(flowOf(TRIGGER, GREETING, HOURS), 'trigger', 'next', 'greeting'), 'greeting', 'next', 'hours');
    const removed = removeNode(joined, 'greeting');
    expect(removed.nodes.map((node) => node.id)).toEqual(['trigger', 'hours']);
    expect(removed.edges).toEqual([]);
  });

  it('never removes the trigger', () => {
    const flow = flowOf(TRIGGER, GREETING);
    expect(removeNode(flow, 'trigger')).toBe(flow);
  });

  it('removes a line on its own', () => {
    const joined = connect(flowOf(TRIGGER, GREETING), 'trigger', 'next', 'greeting');
    expect(removeEdge(joined, joined.edges[0].id).edges).toEqual([]);
    expect(removeEdge(joined, 'no-such-line')).toBe(joined);
  });

  it('adds a new, empty message step where it was dropped, in whole canvas units', () => {
    const step = newNode('sendMessage', { x: 10.6, y: 20.2 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'sendMessage', position: { x: 11, y: 20 }, text: '' });
    expect(addNode(flowOf(TRIGGER), step).nodes).toHaveLength(2);
  });

  it('adds a new question with no text and no name for its answer yet', () => {
    const step = newNode('askQuestion', { x: 10, y: 20 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'askQuestion', position: { x: 10, y: 20 }, text: '', variable: '' });
  });

  it('joins a question to the step that uses its answer', () => {
    const joined = connect(flowOf(TRIGGER, GUESTS, GREETING), 'guests', 'next', 'greeting');
    expect(joined.edges).toEqual([expect.objectContaining({ from: 'guests', port: 'next', to: 'greeting' })]);
  });

  it('lists the names the questions keep answers under, once each and sorted', () => {
    const flow = flowOf(TRIGGER, GUESTS, question('q2', 'name'), question('q3', 'guests'), GREETING);
    expect(keptVariables(flow)).toEqual(['guests', 'name']);
  });

  it('leaves out an answer with no name yet or a name that isn’t valid', () => {
    const flow = flowOf(TRIGGER, question('q1', ''), question('q2', 'two words'), question('q3', '4guests'));
    expect(keptVariables(flow)).toEqual([]);
  });

  it('adds a new Set variable with no name and no value yet', () => {
    const step = newNode('setVariable', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'setVariable', position: { x: 0, y: 0 }, variable: '', value: '' });
  });

  it('lists the names Set variables keep values under with the questions’ answers', () => {
    const plan: FlowNode = { id: 's1', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'plan', value: 'gold' };
    const sameAsQuestion: FlowNode = { id: 's2', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'guests', value: '4' };
    expect(keptVariables(flowOf(TRIGGER, GUESTS, plan, sameAsQuestion))).toEqual(['guests', 'plan']);
  });

  it('lists each kept value with the steps that set it, in the flow’s order', () => {
    const fourMore: FlowNode = { id: 's1', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'guests', value: '4' };
    const name = question('q2', 'name');
    const expected = [{ name: 'guests', setBy: [GUESTS, fourMore] }, { name: 'name', setBy: [name] }];
    expect(keptValues(flowOf(TRIGGER, GUESTS, name, fourMore, question('q3', 'two words')))).toEqual(expected);
  });

  it('adds a new condition that checks nothing yet, with "is" picked', () => {
    const step = newNode('condition', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'condition', position: { x: 0, y: 0 }, variable: '', operator: 'IS', value: '' });
  });

  it('joins a condition’s yes and no to different steps', () => {
    const check: FlowNode = { id: 'check', type: 'condition', position: { x: 0, y: 0 }, variable: 'guests', operator: 'IS', value: 'yes' };
    const joined = connect(connect(flowOf(TRIGGER, check, GREETING, HOURS), 'check', 'yes', 'greeting'), 'check', 'no', 'hours');
    expect(joined.edges.map((edge) => edge.port + '→' + edge.to)).toEqual(['yes→greeting', 'no→hours']);
    expect(connect(joined, 'check', 'next', 'greeting')).toBe(joined);
  });

  it('starts a condition’s no line one port below its yes line', () => {
    const check: FlowNode = { id: 'check', type: 'condition', position: { x: 100, y: 200 }, variable: '', operator: 'IS', value: '' };
    expect(outputAnchor(check, 'yes')).toEqual({ x: 360, y: 230 });
    expect(outputAnchor(check, 'no')).toEqual({ x: 360, y: 260 });
  });

  it('moves a step without touching the others', () => {
    const moved = moveNode(flowOf(TRIGGER, GREETING), 'greeting', { x: 500, y: 40 });
    expect(moved.nodes[1].position).toEqual({ x: 500, y: 40 });
    expect(moved.nodes[0]).toBe(TRIGGER);
  });

  it('draws a line from the output on the right to the input on the left', () => {
    const joined = connect(flowOf(TRIGGER, GREETING), 'trigger', 'next', 'greeting');
    expect(edgePathsOf(joined)[0].path).toMatch(/^M 260 30 C .* 400 30$/);
  });

  it('keeps the point under the cursor in place when zooming', () => {
    const view = { x: 100, y: 50, zoom: 1 };
    const cursor = { x: 300, y: 200 };
    const before = toCanvas(view, cursor);
    const after = toCanvas(zoomAt(view, 1.5, cursor), cursor);
    expect(after.x).toBeCloseTo(before.x);
    expect(after.y).toBeCloseTo(before.y);
  });

  it('fits the whole flow on screen without zooming in past 100%', () => {
    const small = fitView(flowOf(TRIGGER, GREETING), 2000, 1200);
    expect(small.zoom).toBe(1);
    const wide = fitView(flowOf(TRIGGER, { ...GREETING, position: { x: 3000, y: 0 } }), 1000, 800);
    expect(wide.zoom).toBeLessThan(1);
  });
});

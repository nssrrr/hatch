import { variableNames, variablesOf } from './flow-variables';
import { addNode, connect, fitView, edgePathsOf, moveNode, newNode, outputAnchor, outputPorts, portLabel, portLabelOf, removeEdge, removeNode, replaceNode, toCanvas, withDefaults, zoomAt } from './flow-graph';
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
    expect(variableNames(flow)).toEqual(['guests', 'name']);
  });

  it('leaves out an answer with no name yet or a name that isn’t valid', () => {
    const flow = flowOf(TRIGGER, question('q1', ''), question('q2', 'two words'), question('q3', '4guests'));
    expect(variableNames(flow)).toEqual([]);
  });

  it('adds a new Set variable with no name and no value yet', () => {
    const step = newNode('setVariable', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'setVariable', position: { x: 0, y: 0 }, variable: '', value: '' });
  });

  it('lists the names Set variables keep values under with the questions’ answers', () => {
    const plan: FlowNode = { id: 's1', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'plan', value: 'gold' };
    const sameAsQuestion: FlowNode = { id: 's2', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'guests', value: '4' };
    expect(variableNames(flowOf(TRIGGER, GUESTS, plan, sameAsQuestion))).toEqual(['guests', 'plan']);
  });

  it('lists each kept value with the steps that set it, in the flow’s order', () => {
    const fourMore: FlowNode = { id: 's1', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'guests', value: '4' };
    const name = question('q2', 'name');
    const expected = [{ name: 'guests', setBy: [GUESTS, fourMore] }, { name: 'name', setBy: [name] }];
    expect(variablesOf(flowOf(TRIGGER, GUESTS, name, fourMore, question('q3', 'two words')))).toEqual(expected);
  });

  it('adds a new Parse that looks for a number in nothing yet', () => {
    const step = newNode('parse', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'parse', position: { x: 0, y: 0 }, source: '', kind: 'NUMBER', variable: '' });
  });

  it('counts a Parse as setting the name it keeps what it finds under', () => {
    const count: FlowNode = { id: 'p1', type: 'parse', position: { x: 0, y: 0 }, source: 'guests', kind: 'NUMBER', variable: 'count' };
    expect(variablesOf(flowOf(TRIGGER, GUESTS, count))).toEqual([{ name: 'count', setBy: [count] }, { name: 'guests', setBy: [GUESTS] }]);
  });

  it('counts each value a Webhook saves from its answer, and leaves out a name that isn\'t valid yet', () => {
    const lookup: FlowNode = { id: 'w1', type: 'webhook', position: { x: 0, y: 0 }, url: '', saves: [{ path: 'order.status', variable: 'status' }, { path: 'order.total', variable: '2total' }] };
    expect(variablesOf(flowOf(TRIGGER, GUESTS, lookup))).toEqual([{ name: 'guests', setBy: [GUESTS] }, { name: 'status', setBy: [lookup] }]);
  });

  it('gives a Webhook saved before it could keep values no saves', () => {
    const old = { id: 'w1', type: 'webhook', position: { x: 0, y: 0 }, url: 'https://example.com' } as unknown as FlowNode;
    expect(withDefaults(flowOf(TRIGGER, old))!.nodes[1]).toMatchObject({ saves: [] });
  });

  it('gives Buttons an output per button, named by its title, and other', () => {
    const buttons: FlowNode = { id: 'b1', type: 'buttons', position: { x: 0, y: 0 }, text: 'Pick up or delivery?', choices: [{ id: 'pickup', title: 'Pick up' }, { id: 'delivery', title: '' }], variable: '' };
    expect(outputPorts(buttons)).toEqual(['pickup', 'delivery', 'other']);
    expect(outputPorts(buttons).map((port) => portLabelOf(buttons, port))).toEqual(['Pick up', 'untitled', 'other']);
  });

  it('gives a new Delay five minutes and one way on', () => {
    const delay = newNode('delay', { x: 0, y: 0 });
    expect(delay).toMatchObject({ type: 'delay', amount: 5, unit: 'MINUTES' });
    expect(outputPorts(delay)).toEqual(['next']);
  });

  it('gives a new Webhook no address and a way on for worked and for didn\'t work', () => {
    const webhook = newNode('webhook', { x: 0, y: 0 });
    expect(webhook).toMatchObject({ type: 'webhook', url: '' });
    expect(outputPorts(webhook)).toEqual(['worked', 'didntWork']);
    expect(outputPorts(webhook).map((port) => portLabelOf(webhook, port))).toEqual(['worked', "didn't work"]);
  });

  it('gives a Hand over no outputs, so nothing can follow it', () => {
    const handOver = newNode('handOver', { x: 0, y: 0 });
    expect(outputPorts(handOver)).toEqual([]);
    const message = newNode('sendMessage', { x: 300, y: 0 });
    expect(connect(flowOf(TRIGGER, handOver, message), handOver.id, 'next', message.id).edges).toEqual([]);
  });

  it('drops the line from a button that is removed, and keeps the others', () => {
    const buttons: FlowNode = { id: 'b1', type: 'buttons', position: { x: 0, y: 0 }, text: 'Pick up or delivery?', choices: [{ id: 'pickup', title: 'Pick up' }, { id: 'delivery', title: 'Delivery' }], variable: '' };
    const joined = connect(connect(flowOf(buttons, GREETING, HOURS), 'b1', 'pickup', 'greeting'), 'b1', 'delivery', 'hours');
    const fewer = replaceNode(joined, { ...buttons, choices: [{ id: 'delivery', title: 'Delivery' }] });
    expect(fewer.edges.map((edge) => edge.port)).toEqual(['delivery']);
  });

  it('gives a List an output per choice, named by its title, and other', () => {
    const list: FlowNode = { id: 'l1', type: 'list', position: { x: 0, y: 0 }, text: 'Which bread?', buttonLabel: 'See the breads', choices: [{ id: 'rye', title: 'Rye', description: 'Dark and dense' }], variable: '' };
    expect(outputPorts(list).map((port) => portLabelOf(list, port))).toEqual(['Rye', 'other']);
  });

  it('gives a Send template that waits an output per quick reply, named by its text, and other', () => {
    const template: FlowNode = { id: 't1', type: 'sendTemplate', position: { x: 0, y: 0 }, templateName: 'order_ready', language: 'en_US', header: null, body: 'Hi', headerValues: [], bodyValues: [], waitForTap: true, quickReplies: ['On my way', 'Need more time'], variable: '' };
    expect(outputPorts(template).map((port) => portLabelOf(template, port))).toEqual(['On my way', 'Need more time', 'other']);
    expect(outputPorts({ ...template, waitForTap: false })).toEqual(['next']);
  });

  it('fills in what a Send template saved before it could wait is missing', () => {
    const saved = { id: 't1', type: 'sendTemplate', position: { x: 0, y: 0 }, templateName: 'order_ready', language: 'en_US', header: null, body: 'Hi', headerValues: [], bodyValues: [] } as unknown as FlowNode;
    const loaded = withDefaults({ nodes: [saved], edges: [] });
    expect(loaded?.nodes[0]).toEqual({ ...saved, waitForTap: false, quickReplies: [], variable: '' });
  });

  it('adds a new List with one untitled choice and no button label', () => {
    const step = newNode('list', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'list', position: { x: 0, y: 0 }, text: '', buttonLabel: '', choices: [{ id: expect.stringMatching(/^c[a-z0-9]{6}$/), title: '', description: '' }], variable: '' });
  });

  it('adds new Buttons with one untitled button', () => {
    const step = newNode('buttons', { x: 0, y: 0 });
    expect(step).toEqual({ id: expect.stringMatching(/^n[a-z0-9]{6}$/), type: 'buttons', position: { x: 0, y: 0 }, text: '', choices: [{ id: expect.stringMatching(/^c[a-z0-9]{6}$/), title: '' }], variable: '' });
  });

  it('counts Buttons as setting the name they keep the tap under', () => {
    const how: FlowNode = { id: 'b1', type: 'buttons', position: { x: 0, y: 0 }, text: 'How?', choices: [{ id: 'a', title: 'A' }], variable: 'how' };
    expect(variableNames(flowOf(TRIGGER, how))).toEqual(['how']);
  });

  it('names a Parse’s ports found and not found, the not found one port below', () => {
    const parse: FlowNode = { id: 'p1', type: 'parse', position: { x: 100, y: 200 }, source: '', kind: 'NUMBER', variable: '' };
    expect(['found', 'notFound'].map(portLabel)).toEqual(['found', 'not found']);
    expect(outputAnchor(parse, 'notFound')).toEqual({ x: 360, y: 260 });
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

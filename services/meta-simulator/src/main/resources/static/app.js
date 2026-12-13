// The simulator's page: the pretend businesses and webhook log on the left, the customer's phone on the right.
// It only talks to the simulator's own API, and polls it every 2 seconds. Each part redraws only when its data
// changed, so open payloads, scroll positions and "Copied" labels survive the polling.

const POLL_MS = 2000;
const COPIED_MS = 1200;
const BUSINESS_TICKS = { ACCEPTED: '…', SENT: '✓ sent', DELIVERED: '✓✓ delivered', READ: '✓✓ read', FAILED: '⚠ failed' };
const WINDOW_CLOSED = 'Failed: this customer hasn’t written to the business in the last 24 hours (Meta error 131047)';
// Reasons Meta gives when it rejects a template
const REJECTION_REASONS = ['INVALID_FORMAT', 'INCORRECT_CATEGORY', 'PROMOTIONAL', 'ABUSIVE_CONTENT', 'TAG_CONTENT_MISMATCH', 'SCAM'];
const page = { state: null, secretShown: false, drawn: {} };

document.addEventListener('DOMContentLoaded', start);

function start() {
  byId('composer').addEventListener('submit', sendMessage);
  byId('business-select').addEventListener('change', drawPhone);
  byId('customer-number').addEventListener('input', drawPhone);
  byId('reveal-secret').addEventListener('click', toggleSecret);
  byId('copy-secret').addEventListener('click', () => copy(page.state.app_secret, byId('copy-secret')));
  byId('submit-template').addEventListener('submit', submitTemplate);
  refresh();
  setInterval(refresh, POLL_MS);
}

async function refresh() {
  const response = await fetch('sim/api/state').catch(() => null);
  if (!response) return showConnectionError('Lost the simulator. Is it running?');
  if (!response.ok) return showConnectionError(`The simulator answered ${response.status}`);
  byId('connection-error').hidden = true;
  page.state = await response.json();
  drawApp();
  if (changed('businesses', page.state.businesses)) drawBusinesses();
  const templates = templatesView();
  if (changed('templates', templates)) drawTemplates(templates);
  if (changed('deliveries', page.state.deliveries)) drawDeliveries();
  if (changed('hookAddresses', page.state.businesses)) drawHookAddresses();
  if (changed('hookCalls', page.state.hook_calls)) drawHookCalls();
  drawPhone();
  readOpenChat();
}

// --- Meta side ---

function drawApp() {
  byId('webhook-url').textContent = page.state.webhook_url;
  byId('app-secret').textContent = page.secretShown ? page.state.app_secret : '•'.repeat(24);
  byId('reveal-secret').textContent = page.secretShown ? 'Hide' : 'Show';
}

function toggleSecret() {
  page.secretShown = !page.secretShown;
  drawApp();
}

function drawBusinesses() {
  byId('businesses').replaceChildren(...page.state.businesses.map(businessCard));
  drawBusinessSelect();
  drawTemplateBusinessSelect();
}

function businessCard(business) {
  const head = element('div', 'business-head');
  head.append(avatar(business.name), nameAndNumber(business), subscribedPill(business.subscribed));
  const card = element('article', 'card business');
  card.append(head, field('WABA ID', business.waba_id), field('Phone number ID', business.phone_number_id), field('Access token', business.access_token));
  return card;
}

function nameAndNumber(business) {
  const block = element('div', 'name-block');
  block.append(element('strong', '', business.name), element('span', 'muted', business.display_phone_number));
  return block;
}

function subscribedPill(subscribed) {
  if (subscribed) return element('span', 'pill ok', 'Subscribed');
  return element('span', 'pill', 'Not subscribed');
}

function field(label, value) {
  const button = element('button', 'ghost', 'Copy');
  button.type = 'button';
  button.addEventListener('click', () => copy(value, button));
  const row = element('div', 'field');
  row.append(element('span', 'field-label', label), element('code', 'field-value', value), button);
  return row;
}

function drawDeliveries() {
  const deliveries = page.state.deliveries;
  if (deliveries.length === 0) return byId('deliveries').replaceChildren(element('li', 'empty', 'No webhooks yet. Send a message from the phone.'));
  byId('deliveries').replaceChildren(...deliveries.map(deliveryItem));
}

function deliveryItem(delivery) {
  const head = element('div', 'delivery-head');
  head.append(element('span', `pill ${outcomeOf(delivery)}`, delivery.http_status ?? 'not sent'), element('strong', '', delivery.business_name), element('time', 'muted', timeOf(delivery.at)));
  const payload = element('details');
  payload.append(element('summary', '', 'Payload'), element('pre', '', pretty(delivery.payload)));
  const item = element('li', 'delivery');
  item.append(head, element('p', 'delivery-result', delivery.result), payload);
  return item;
}

// --- Your systems (the businesses' own, for Hatch's Webhook steps) ---

function drawHookAddresses() {
  byId('hook-addresses').replaceChildren(...page.state.businesses.map(hookAddress));
}

function hookAddress(business) {
  const url = location.origin + business.hook_path;
  const copyButton = element('button', 'ghost', 'Copy');
  copyButton.type = 'button';
  copyButton.addEventListener('click', () => copy(url, copyButton));
  const row = element('div', 'hook-address');
  row.append(element('strong', '', business.name), element('code', 'hook-url', url), copyButton);
  const card = element('div', 'card hook-card');
  card.append(row, hookAnswerForm(business), hookSecretForm(business));
  return card;
}

// Hatch's webhook secret for this business, pasted from Hatch's Settings, to check its calls' signatures with. The
// simulator never sends it back, so the field stays empty and the label says whether one is set.
function hookSecretForm(business) {
  const secret = element('input');
  secret.type = 'password';
  secret.autocomplete = 'off';
  secret.placeholder = business.hook_secret_set ? 'Paste a new one to replace it' : 'whsec_…';
  const state = business.hook_secret_set ? 'set ✓' : 'not set';
  const save = element('button', '', 'Save secret');
  save.type = 'submit';
  const error = element('p', 'error');
  error.hidden = true;
  const form = element('form', 'hook-form');
  form.append(labelled(`Hatch's webhook secret (${state})`, secret, 'wide'), save, error);
  form.addEventListener('submit', (event) => saveHook(event, business, 'secret', { secret: secret.value }, error));
  return form;
}


// How this business's system answers, editable: a status, a wait and a body
function hookAnswerForm(business) {
  const answer = business.hook_answer;
  const status = numberInput(answer.status, 200, 599, 'Status');
  const delay = numberInput(answer.delay_seconds, 0, 30, 'Wait (s)');
  const body = element('textarea');
  body.rows = 3;
  body.spellcheck = false;
  body.value = answer.body;
  const save = element('button', '', 'Save answer');
  save.type = 'submit';
  const error = element('p', 'error');
  error.hidden = true;
  const form = element('form', 'hook-form');
  form.append(status.label, delay.label, labelled('Answers with', body, 'wide'), save, error);
  form.addEventListener('submit', (event) => saveHook(event, business, 'answer', { status: Number(status.input.value), delay_seconds: Number(delay.input.value), body: body.value }, error));
  return form;
}

function numberInput(value, min, max, text) {
  const input = element('input');
  input.type = 'number';
  input.min = String(min);
  input.max = String(max);
  input.value = String(value);
  return { input, label: labelled(text, input) };
}

function labelled(text, control, className = '') {
  const label = element('label', className, text + ' ');
  label.append(control);
  return label;
}

// part is "answer" or "secret", the two things the page sets on a business's system
async function saveHook(event, business, part, payload, error) {
  event.preventDefault();
  const response = await fetch(`sim/api/hooks/${business.hook_name}/${part}`, { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) }).catch(() => null);
  if (!response) return showHookError(error, 'Lost the simulator. Is it running?');
  if (!response.ok) return showHookError(error, await problemOf(response));
  error.hidden = true;
  await refresh();
}

function showHookError(error, message) {
  error.textContent = message;
  error.hidden = false;
}

function drawHookCalls() {
  const calls = page.state.hook_calls;
  if (calls.length === 0) return byId('hook-calls').replaceChildren(element('li', 'empty', 'No calls yet. Publish a bot with a Webhook step and talk to it from the phone.'));
  byId('hook-calls').replaceChildren(...calls.map(hookCallItem));
}

// How each call's X-Hatch-Signature-256 checked out (HookSignature)
const SIGNATURES = {
  MATCHES: { kind: 'ok', text: 'Signature ✓' },
  DOESNT_MATCH: { kind: 'bad', text: 'Signature ✗' },
  NO_SECRET: { kind: 'muted', text: 'Signature not checked: paste the secret' },
  UNSIGNED: { kind: 'bad', text: 'Not signed' },
};

function hookCallItem(call) {
  const head = element('div', 'delivery-head');
  const signature = SIGNATURES[call.signature];
  const answered = call.answered_status < 300 ? 'pill ok' : 'pill bad';
  head.append(element('span', answered, call.answered_status), element('strong', '', call.business_name), element('span', 'pill ' + signature.kind, signature.text), element('time', 'muted', timeOf(call.at)));
  const headers = Object.entries(call.headers).map(([name, value]) => `${name}: ${value}`).join('\n');
  const body = element('details');
  body.open = true;
  body.append(element('summary', '', 'What Hatch sent'), element('pre', '', headers + '\n\n' + prettyIfJson(call.body)));
  const item = element('li', 'delivery');
  item.append(head, body);
  return item;
}

function prettyIfJson(text) {
  try {
    return pretty(text);
  } catch {
    return text;
  }
}

// --- Templates (WhatsApp Manager) ---

// What the templates part shows: each business's templates, each with the latest webhook about it (deliveries are
// newest first)
function templatesView() {
  return page.state.businesses.map((business) => ({ name: business.name, templates: business.templates.map(withLatestDelivery) }));
}

function withLatestDelivery(template) {
  return { template, delivery: page.state.deliveries.find((delivery) => delivery.subject === template.id) ?? null };
}

function drawTemplates(view) {
  byId('templates').replaceChildren(...view.map(templatesCard));
}

function templatesCard(business) {
  const head = element('div', 'business-head');
  head.append(avatar(business.name), element('strong', '', business.name));
  const list = element('ul', 'template-list');
  list.append(...business.templates.map(templateItem));
  const card = element('article', 'card');
  card.append(head, list);
  return card;
}

function templateItem({ template, delivery }) {
  const head = element('div', 'template-head');
  head.append(element('strong', '', template.name), element('span', 'muted', `${template.language} · ${template.category}`), element('span', `pill ${statusOutcome(template.status)}`, statusText(template)));
  const item = element('li', 'template');
  item.append(head, element('p', 'template-body', bodyOf(template)), reviewActions(template));
  if (delivery) item.append(element('p', 'template-result muted', `Last webhook: ${delivery.result}`));
  return item;
}

function statusText(template) {
  if (template.status === 'REJECTED') return `REJECTED · ${template.rejected_reason}`;
  return template.status;
}

function statusOutcome(status) {
  if (status === 'APPROVED') return 'ok';
  if (status === 'REJECTED') return 'bad';
  return '';
}

function bodyOf(template) {
  const body = template.components.find((component) => component.type === 'BODY');
  return body ? body.text : '(no body)';
}

// The button for the status a template already has is off: Meta only reports changes
function reviewActions(template) {
  const reason = element('select', 'reason');
  reason.append(...REJECTION_REASONS.map((value) => element('option', '', value)));
  const actions = element('div', 'template-actions');
  actions.append(reviewButton(template, 'Approve', 'APPROVED'), reviewButton(template, 'Pause', 'PAUSED'), reason, reviewButton(template, 'Reject', 'REJECTED', reason));
  return actions;
}

function reviewButton(template, label, status, reason) {
  const button = element('button', 'ghost', label);
  button.type = 'button';
  button.disabled = template.status === status;
  button.addEventListener('click', () => review(template, status, reason?.value));
  return button;
}

async function review(template, status, rejectedReason) {
  const request = { status, rejected_reason: rejectedReason };
  const response = await fetch(`sim/api/templates/${template.id}/review`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(request) }).catch(() => null);
  if (!response) return showTemplateError('Lost the simulator. Is it running?');
  if (!response.ok) return showTemplateError(await problemOf(response));
  byId('template-error').hidden = true;
  await refresh();
}

function drawTemplateBusinessSelect() {
  const select = byId('template-business');
  const selected = select.value;
  select.replaceChildren(...page.state.businesses.map(templateBusinessOption));
  if (selected) select.value = selected;
}

function templateBusinessOption(business) {
  const option = element('option', '', business.name);
  option.value = business.waba_id;
  return option;
}

async function submitTemplate(event) {
  event.preventDefault();
  const submission = { waba_id: byId('template-business').value, name: byId('template-name').value.trim(), language: byId('template-language').value.trim(), category: byId('template-category').value, body: byId('template-body').value };
  const response = await fetch('sim/api/templates', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(submission) }).catch(() => null);
  if (!response) return showTemplateError('Lost the simulator. Is it running?');
  if (!response.ok) return showTemplateError(await problemOf(response));
  byId('template-name').value = '';
  byId('template-body').value = '';
  byId('template-error').hidden = true;
  await refresh();
}

function showTemplateError(message) {
  const error = byId('template-error');
  error.textContent = message;
  error.hidden = false;
}

// --- Phone ---

function drawBusinessSelect() {
  const select = byId('business-select');
  const selected = select.value;
  select.replaceChildren(...page.state.businesses.map(businessOption));
  if (selected) select.value = selected;
}

function businessOption(business) {
  const option = element('option', '', `${business.name} · ${business.display_phone_number}`);
  option.value = business.phone_number_id;
  return option;
}

function drawPhone() {
  if (!page.state) return;
  const businessId = byId('business-select').value;
  const messages = page.state.messages.filter((message) => message.phone_number_id === businessId);
  const thread = messages.filter((message) => message.customer_wa_id === digitsOf(byId('customer-number').value));
  if (changed('customers', customersOf(messages))) drawCustomers(customersOf(messages));
  const bubbles = thread.map(bubbleOf);
  if (changed('thread', bubbles)) drawThread(bubbles);
}

// Everyone who has written to this business number, newest name per number, so switching customer is one click
function customersOf(messages) {
  const byNumber = new Map();
  for (const message of messages) {
    if (message.sender !== 'CUSTOMER') continue;
    byNumber.set(message.customer_wa_id, message.customer_name);
  }
  return [...byNumber].map(([number, name]) => ({ number, name }));
}

function drawCustomers(customers) {
  byId('customers').replaceChildren(...customers.map(customerChip));
}

function customerChip(customer) {
  const chip = element('button', 'chip', `${customer.name} · ${customer.number}`);
  chip.type = 'button';
  chip.addEventListener('click', () => switchCustomer(customer));
  return chip;
}

function switchCustomer(customer) {
  byId('customer-name').value = customer.name;
  byId('customer-number').value = customer.number;
  drawPhone();
}

// The customer's own messages sit on the right with their webhook delivery; the business's replies on the left
function bubbleOf(message) {
  if (message.sender === 'BUSINESS') return businessBubbleOf(message);
  const delivery = page.state.deliveries.find((item) => item.subject === message.wamid);
  return { side: 'from-customer', text: message.text, time: timeOf(message.sent_at), tick: tickOf(delivery), outcome: delivery ? outcomeOf(delivery) : '', detail: delivery ? delivery.result : 'No delivery recorded' };
}

// A reply shows what Meta reports to the business about it, with status webhooks
function businessBubbleOf(message) {
  const failed = message.status === 'FAILED';
  const detail = failed ? WINDOW_CLOSED : 'Sent by the business through the Graph API';
  return { side: 'from-business', text: message.text, time: timeOf(message.sent_at), tick: BUSINESS_TICKS[message.status], outcome: failed ? 'bad' : '', detail, wamid: message.wamid, choices: choicesOf(message), menu: message.list_button ?? null };
}

// A template's quick replies and an interactive message's reply buttons or list rows look and tap the same. The phone
// redraws on every poll, so a list shows its rows open, under the label of the button that would open it.
function choicesOf(message) {
  const quickReplies = (message.quick_replies ?? []).map((title) => ({ title, description: null }));
  return [...quickReplies, ...(message.choices ?? [])];
}

// WhatsApp marks a chat read while it's on screen, and Meta then tells the business. A failed call is tried again on
// the next poll.
function readOpenChat() {
  if (document.visibilityState !== 'visible') return;
  const chat = { phone_number_id: byId('business-select').value, customer_wa_id: digitsOf(byId('customer-number').value) };
  const unread = page.state.messages.filter((message) => message.phone_number_id === chat.phone_number_id && message.customer_wa_id === chat.customer_wa_id && message.status === 'DELIVERED');
  if (unread.length === 0) return;
  fetch('sim/api/chats/read', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(chat) }).then(warnIfRefused).catch((error) => console.warn('Couldn’t mark the chat read; trying again on the next poll.', error));
}

function warnIfRefused(response) {
  if (response.ok) return;
  console.warn(`Marking the chat read was refused with ${response.status}; trying again on the next poll.`);
}

function drawThread(bubbles) {
  const thread = byId('thread');
  if (bubbles.length === 0) return thread.replaceChildren(element('li', 'empty', 'Say hello to the business. Your message goes to Hatch as a webhook.'));
  thread.replaceChildren(...bubbles.map(bubbleItem));
  thread.scrollTop = thread.scrollHeight;
}

function bubbleItem(bubble) {
  const meta = element('span', 'bubble-meta', bubble.tick ? `${bubble.time} · ${bubble.tick}` : bubble.time);
  meta.title = bubble.detail;
  const item = element('li', `bubble ${bubble.side} ${bubble.outcome}`);
  item.append(element('p', 'bubble-text', bubble.text), meta);
  if (bubble.choices?.length) item.append(choiceButtonsOf(bubble));
  return item;
}

// A message's buttons, under its bubble. Tapping one answers it, as Meta's "button" or "interactive" message.
function choiceButtonsOf(bubble) {
  const list = element('div', 'choice-buttons');
  if (bubble.menu) list.append(element('p', 'list-menu', '☰ ' + bubble.menu));
  for (const choice of bubble.choices) list.append(choiceButton(bubble.wamid, choice));
  return list;
}

function choiceButton(wamid, choice) {
  const button = element('button', 'choice-button', '↩ ' + choice.title);
  button.type = 'button';
  if (choice.description) button.append(element('span', 'choice-description', choice.description));
  button.addEventListener('click', () => tapChoice(wamid, choice.title));
  return button;
}

async function tapChoice(wamid, text) {
  const tap = { wamid, customer_name: byId('customer-name').value, text };
  const response = await fetch('sim/api/taps', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(tap) }).catch(() => null);
  if (!response) return showError('Lost the simulator. Is it running?');
  if (!response.ok) return showError(await problemOf(response));
  hideError();
  await refresh();
}

function tickOf(delivery) {
  if (!delivery) return '…';
  if (outcomeOf(delivery) === 'ok') return '✓ delivered to Hatch';
  if (delivery.http_status) return `⚠ Hatch answered ${delivery.http_status}`;
  return '⚠ not delivered';
}

async function sendMessage(event) {
  event.preventDefault();
  const text = byId('text');
  const message = { phone_number_id: byId('business-select').value, customer_name: byId('customer-name').value, customer_wa_id: byId('customer-number').value, text: text.value };
  // Cleared straight away, like any chat app, so whatever is typed while this one is on its way starts fresh
  text.value = '';
  const response = await fetch('sim/api/messages', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(message) }).catch(() => null);
  if (!response) return keepUnsent(message.text, 'Lost the simulator. Is it running?');
  if (!response.ok) return keepUnsent(message.text, await problemOf(response));
  hideError();
  await refresh();
}

// Puts a message that didn't go out back in the box, unless something new is already being typed there
function keepUnsent(unsent, error) {
  const text = byId('text');
  if (text.value === '') text.value = unsent;
  showError(error);
}

async function problemOf(response) {
  const problem = await response.json().catch(() => null);
  return problem?.detail ?? `The simulator answered ${response.status}`;
}

// --- Helpers ---

function byId(id) {
  return document.getElementById(id);
}

function element(tag, className = '', text = '') {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== '') node.textContent = text;
  return node;
}

function avatar(name) {
  const words = name.split(' ');
  const initials = words.map((word) => word[0]).join('');
  const circle = element('span', 'avatar', initials.slice(0, 2));
  circle.style.setProperty('--hue', String(hueOf(name)));
  return circle;
}

function hueOf(text) {
  let hash = 0;
  for (const char of text) hash = (hash * 31 + char.charCodeAt(0)) % 360;
  return hash;
}

function outcomeOf(delivery) {
  const status = delivery.http_status;
  if (status >= 200 && status < 300) return 'ok';
  return 'bad';
}

// Draws each part only when its data changed since it was last drawn
function changed(part, data) {
  const json = JSON.stringify(data);
  if (page.drawn[part] === json) return false;
  page.drawn[part] = json;
  return true;
}

function digitsOf(text) {
  return text.replace(/\D/g, '');
}

function timeOf(iso) {
  return new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

function pretty(json) {
  return JSON.stringify(JSON.parse(json), null, 2);
}

async function copy(value, button) {
  await navigator.clipboard.writeText(value);
  button.textContent = 'Copied';
  setTimeout(() => button.textContent = 'Copy', COPIED_MS);
}

function showError(message) {
  const error = byId('phone-error');
  error.textContent = message;
  error.hidden = false;
}

function hideError() {
  byId('phone-error').hidden = true;
}

function showConnectionError(message) {
  const error = byId('connection-error');
  error.textContent = message;
  error.hidden = false;
}

// The simulator's page: the pretend businesses and webhook log on the left, the customer's phone on the right.
// It only talks to the simulator's own API, and polls it every 2 seconds. Each part redraws only when its data
// changed, so open payloads, scroll positions and "Copied" labels survive the polling.

const POLL_MS = 2000;
const COPIED_MS = 1200;
const page = { state: null, secretShown: false, drawn: {} };

document.addEventListener('DOMContentLoaded', start);

function start() {
  byId('composer').addEventListener('submit', sendMessage);
  byId('business-select').addEventListener('change', drawPhone);
  byId('customer-number').addEventListener('input', drawPhone);
  byId('reveal-secret').addEventListener('click', toggleSecret);
  byId('copy-secret').addEventListener('click', () => copy(page.state.app_secret, byId('copy-secret')));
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
  if (changed('deliveries', page.state.deliveries)) drawDeliveries();
  drawPhone();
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
  for (const message of messages) byNumber.set(message.customer_wa_id, message.customer_name);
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

function bubbleOf(message) {
  const delivery = page.state.deliveries.find((item) => item.wamid === message.wamid);
  return { text: message.text, time: timeOf(message.sent_at), tick: tickOf(delivery), outcome: delivery ? outcomeOf(delivery) : '', detail: delivery ? delivery.result : 'No delivery recorded' };
}

function drawThread(bubbles) {
  const thread = byId('thread');
  if (bubbles.length === 0) return thread.replaceChildren(element('li', 'empty', 'Say hello to the business. Your message goes to Hatch as a webhook.'));
  thread.replaceChildren(...bubbles.map(bubbleItem));
  thread.scrollTop = thread.scrollHeight;
}

function bubbleItem(bubble) {
  const meta = element('span', 'bubble-meta', `${bubble.time} · ${bubble.tick}`);
  meta.title = bubble.detail;
  const item = element('li', `bubble ${bubble.outcome}`);
  item.append(element('p', 'bubble-text', bubble.text), meta);
  return item;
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

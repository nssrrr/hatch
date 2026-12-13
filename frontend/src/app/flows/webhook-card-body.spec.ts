import { WebhookNode } from './flow.models';
import { webhookHost } from './webhook-card-body';

function webhook(url: string): WebhookNode {
  return { id: 'w1', type: 'webhook', position: { x: 0, y: 0 }, url, saves: [] };
}

describe('webhookHost', () => {
  it('names the host the Webhook calls', () => {
    expect(webhookHost(webhook(' https://orders.example.com/hatch?key=1 '))).toBe('orders.example.com');
  });

  it('names nothing while the address is only half typed', () => {
    expect(webhookHost(webhook('example.com/orders'))).toBeNull();
  });
});

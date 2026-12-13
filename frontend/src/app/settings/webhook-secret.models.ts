// The workspace's secret for checking its Webhook calls' X-Hatch-Signature-256, as flow-engine returns it, and when it
// was made
export interface WebhookSecret {
  secret: string;
  madeAt: string;
}

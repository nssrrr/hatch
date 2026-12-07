// A connected WhatsApp Business number, as whatsapp-connector returns it. The access token never comes back.
export interface WhatsAppAccount {
  id: string;
  phoneNumberId: string;
  wabaId: string;
  displayNumber: string;
  verifiedName: string;
  connectedAt: string;
}

// What the customer copies from Meta's developer dashboard
export interface ConnectAccountRequest {
  phoneNumberId: string;
  wabaId: string;
  accessToken: string;
}

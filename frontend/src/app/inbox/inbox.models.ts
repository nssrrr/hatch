// What inbox-service returns. Messages come oldest first, ordered by Meta's time with ties broken by arrival.
export interface InboxMessage {
  id: string;
  direction: 'INCOMING' | 'OUTGOING';
  type: string;
  text: string | null;
  sentAt: string;
}

// One chat in the list. contactName is null when the customer has no WhatsApp profile name.
export interface Conversation {
  id: string;
  contactWaId: string;
  contactName: string | null;
  phoneNumberId: string;
  lastMessage: InboxMessage;
}

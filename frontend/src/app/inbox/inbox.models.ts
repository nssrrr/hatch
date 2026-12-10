// Where an outgoing message is on its way to the customer. Customers' own messages have no status.
export type MessageStatus = 'SENDING' | 'SENT' | 'DELIVERED' | 'READ' | 'FAILED';

// Who wrote an outgoing message: an agent in the inbox, or a bot. Customers' own messages have none.
export type MessageSender = 'AGENT' | 'BOT';

// What inbox-service returns. Messages come oldest first, ordered by Meta's time with ties broken by arrival.
// status and sender are set on outgoing messages, sentByName only on an agent's reply. failureReason explains an outgoing
// message that wasn't sent.
export interface InboxMessage {
  id: string;
  direction: 'INCOMING' | 'OUTGOING';
  type: string;
  text: string | null;
  sentAt: string;
  status: MessageStatus | null;
  sender: MessageSender | null;
  sentByName: string | null;
  failureReason: string | null;
}

// One chat in the list. contactName is null when the customer has no WhatsApp profile name. replyWindowClosesAt is when
// WhatsApp's 24-hour window for free-form replies closes; null if the customer never wrote.
export interface Conversation {
  id: string;
  contactWaId: string;
  contactName: string | null;
  phoneNumberId: string;
  replyWindowClosesAt: string | null;
  lastMessage: InboxMessage;
}

// The browser picks the reply's ID, so sending the same request again can't send the reply twice
export interface ReplyRequest {
  id: string;
  text: string;
}

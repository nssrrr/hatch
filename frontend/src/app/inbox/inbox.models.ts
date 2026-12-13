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
  // Set only on a template an agent sent; text is then its filled-in body
  templateName: string | null;
  templateLanguage: string | null;
  // The titles of a bot's buttons, under its interactive message
  choices: string[] | null;
}

// One chat in the list. contactName is null when the customer has no WhatsApp profile name. replyWindowClosesAt is when
// WhatsApp's 24-hour window for free-form replies closes; null if the customer never wrote. handledBy says whether bots or
// the team answer. While the team has it, either a bot handed it over (handedOverBy, the bot's name, handoverNote and
// handedOverAt) or an agent took it (takenOverBy and takenOverAt). All null while bots have it.
export interface Conversation {
  id: string;
  contactWaId: string;
  contactName: string | null;
  phoneNumberId: string;
  replyWindowClosesAt: string | null;
  lastMessage: InboxMessage;
  handledBy: 'BOT' | 'TEAM';
  handedOverBy: string | null;
  handoverNote: string | null;
  handedOverAt: string | null;
  takenOverBy: string | null;
  takenOverAt: string | null;
}

// The browser picks the reply's ID, so sending the same request again can't send the reply twice
export interface ReplyRequest {
  id: string;
  text: string;
}

// An approved template, with a value for each variable in order, as the template picker fills it in. text is the filled-in
// body, for the chat to show; WhatsApp gets the template itself.
export interface TemplateMessage {
  name: string;
  language: string;
  headerValues: string[];
  bodyValues: string[];
  text: string;
}

// As with a reply, the browser picks the ID
export interface TemplateSendRequest extends TemplateMessage {
  id: string;
}

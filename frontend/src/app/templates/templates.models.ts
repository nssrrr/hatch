// A WhatsApp message template as whatsapp-connector returns it: Meta's components flattened for showing.
// status is Meta's word for it: APPROVED, PENDING, REJECTED, PAUSED, DISABLED and a few rarer ones.
export interface Template {
  id: string;
  wabaId: string;
  name: string;
  language: string;
  category: string;
  status: string;
  rejectedReason: string | null;
  header: TemplateHeader | null;
  body: string | null;
  // The sample values for the body's {{1}}, {{2}}…, in order, as the business gave them to Meta
  bodyExamples: string[];
  footer: string | null;
  buttons: TemplateButton[];
  syncedAt: string;
}

// format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION; only a TEXT header has text, and example is its {{1}}'s sample value
export interface TemplateHeader {
  format: string;
  text: string | null;
  example: string | null;
}

// type is QUICK_REPLY, URL, PHONE_NUMBER or a rarer one; url and phoneNumber are set only for their own type
export interface TemplateButton {
  type: string;
  text: string;
  url: string | null;
  phoneNumber: string | null;
}

// What a sync changed. All zeros means everything was already up to date.
export interface TemplateSyncResult {
  added: number;
  updated: number;
  removed: number;
  refused: RefusedBusinessAccount[];
}

// A business account whose templates Meta wouldn't share on a sync, with Meta's reason
export interface RefusedBusinessAccount {
  wabaId: string;
  reason: string;
}

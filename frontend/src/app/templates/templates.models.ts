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
  footer: string | null;
  buttons: TemplateButton[];
  syncedAt: string;
}

// format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION; only a TEXT header has text
export interface TemplateHeader {
  format: string;
  text: string | null;
}

export interface TemplateButton {
  type: string;
  text: string;
}

// What a sync changed. All zeros means everything was already up to date.
export interface TemplateSyncResult {
  added: number;
  updated: number;
  removed: number;
}

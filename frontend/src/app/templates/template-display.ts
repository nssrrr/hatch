import { Template, TemplateButton, TemplateHeader } from './templates.models';

// How Hatch shows a template, as plain functions: the preview's parts, the filters and the rejection reason for the
// Templates page, and the blanks, the filled-in body and the header for the inbox's picker and chat bubbles.

// A run of a preview's text: plain text, or a variable shown by its example value
export interface PreviewPart {
  text: string;
  variable: boolean;
}

export interface PreviewButton {
  text: string;
  // SVG path data for the button's icon, drawn in a 24×24 box
  icon: string;
  // Where it goes, for the tooltip: "Opens https://example.com/menu"
  hint: string;
}

export type TemplateFilter = 'all' | 'ready' | 'review' | 'rejected';

export interface FilterChoice {
  filter: TemplateFilter;
  label: string;
}

export const TEMPLATE_FILTERS: FilterChoice[] = [
  { filter: 'all', label: 'All' },
  { filter: 'ready', label: 'Ready' },
  { filter: 'review', label: 'In review' },
  { filter: 'rejected', label: 'Rejected' },
];

// Ready means approved, so it can be sent. Paused and disabled templates only show under All.
const FILTER_STATUSES: Record<Exclude<TemplateFilter, 'all'>, string> = { ready: 'APPROVED', review: 'PENDING', rejected: 'REJECTED' };

const VARIABLE = /\{\{(\d+)\}\}/g;

const MEDIA_LABELS: Record<string, string> = { IMAGE: 'Image', VIDEO: 'Video', DOCUMENT: 'Document', LOCATION: 'Location' };

const LINK_ICON = 'M14 3h7v7h-2V6.41l-9.29 9.3-1.42-1.42L17.59 5H14V3zM5 5h5v2H5v12h12v-5h2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z';
const PHONE_ICON = 'M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1L6.6 10.8z';
const REPLY_ICON = 'M10 9V5l-7 7 7 7v-4.1c5 0 8.5 1.6 11 5.1-1-5-4-10-11-11z';

// Meta's rejection reasons, as a sentence a business owner can act on
const REJECTION_REASONS: Record<string, string> = {
  PROMOTIONAL: 'It reads like marketing, but its category isn’t Marketing.',
  TAG_CONTENT_MISMATCH: 'What it says doesn’t match its category.',
  INCORRECT_CATEGORY: 'Its category doesn’t fit what it says.',
  INVALID_FORMAT: 'Its format isn’t allowed, for example a variable at the very start or end, or two variables side by side.',
  ABUSIVE_CONTENT: 'Meta found content it doesn’t allow.',
  SCAM: 'Meta thinks it could be used to mislead customers.',
};

// "Hi {{1}}, your order" with the example ["Robin"] reads "Hi ", then Robin as a variable, then ", your order". A
// variable with no example, or an empty one, shows as written, {{1}}.
export function previewParts(text: string | null, examples: readonly string[]): PreviewPart[] {
  if (!text) return [];
  const parts: PreviewPart[] = [];
  let end = 0;
  for (const match of text.matchAll(VARIABLE)) {
    if (match.index > end) parts.push({ text: text.slice(end, match.index), variable: false });
    parts.push({ text: examples[Number(match[1]) - 1] || match[0], variable: true });
    end = match.index + match[0].length;
  }
  if (end < text.length) parts.push({ text: text.slice(end), variable: false });
  return parts;
}

// How many variables a text has: {{1}} used twice is one
export function variableCount(text: string | null): number {
  if (!text) return 0;
  return new Set(Array.from(text.matchAll(VARIABLE), (match) => match[1])).size;
}

// The text with each {{n}} replaced by its value, as the customer gets it
export function filledIn(text: string | null, values: readonly string[]): string {
  if (!text) return '';
  return text.replace(VARIABLE, (variable, number: string) => values[Number(number) - 1] ?? variable);
}

// A text header's parts, with its one example, or the values given instead
export function headerParts(header: TemplateHeader | null, values: readonly string[] | null = null): PreviewPart[] {
  if (!header || header.format !== 'TEXT') return [];
  const examples = header.example ? [header.example] : [];
  return previewParts(header.text, values ?? examples);
}

// A sent template's header as the chat shows it. Its variables' values aren't kept, so a header with variables shows
// nothing; neither does a media header, which mediaLabel names.
export function fixedHeaderText(header: TemplateHeader | null): string | null {
  if (!header || header.format !== 'TEXT' || variableCount(header.text) > 0) return null;
  return header.text;
}

// "Image", "Video"… for a media header; null for a text header or none
export function mediaLabel(header: TemplateHeader | null): string | null {
  if (!header || header.format === 'TEXT') return null;
  return MEDIA_LABELS[header.format] ?? header.format.toLowerCase();
}

export function previewButton(button: TemplateButton): PreviewButton {
  if (button.type === 'URL') return { text: button.text, icon: LINK_ICON, hint: 'Opens ' + (button.url ?? 'a link') };
  if (button.type === 'PHONE_NUMBER') return { text: button.text, icon: PHONE_ICON, hint: 'Calls ' + (button.phoneNumber ?? 'a number') };
  return { text: button.text, icon: REPLY_ICON, hint: 'Sends “' + button.text + '” back as the customer’s reply' };
}

// Why Meta rejected it, or null when it isn't rejected
export function rejectionSentence(template: Template): string | null {
  if (template.status !== 'REJECTED') return null;
  const reason = template.rejectedReason;
  if (!reason) return 'Meta didn’t say why. Check the template in WhatsApp Manager.';
  return REJECTION_REASONS[reason] ?? 'Meta’s reason: ' + reason.toLowerCase().replaceAll('_', ' ') + '.';
}

export function matchesFilter(template: Template, filter: TemplateFilter): boolean {
  if (filter === 'all') return true;
  return template.status === FILTER_STATUSES[filter];
}

// When the newest template was last synced; null with no templates
export function lastSyncedAt(templates: readonly Template[]): string | null {
  let latest: string | null = null;
  for (const template of templates) {
    if (latest !== null && Date.parse(template.syncedAt) <= Date.parse(latest)) continue;
    latest = template.syncedAt;
  }
  return latest;
}

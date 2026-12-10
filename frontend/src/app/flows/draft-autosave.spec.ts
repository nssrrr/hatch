import { HttpErrorResponse } from '@angular/common/http';
import { Subject } from 'rxjs';
import { AUTOSAVE_DELAY_MS, DraftAutosave } from './draft-autosave';
import { SaveFlowRequest } from './flow.models';

interface Sent {
  draft: SaveFlowRequest;
  reply: Subject<void>;
}

const EMPTY = { nodes: [], edges: [] };

describe('DraftAutosave', () => {
  let sent: Sent[];
  let autosave: DraftAutosave;

  beforeEach(() => {
    vi.useFakeTimers();
    sent = [];
    autosave = new DraftAutosave((draft) => recordSend(sent, draft));
  });

  afterEach(() => vi.useRealTimers());

  it('saves the last of several quick changes once the builder has been quiet', () => {
    autosave.changed(draft('Welcome'));
    autosave.changed(draft('Welcome Bot'));
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS - 1);
    expect(sent).toHaveLength(0);
    expect(autosave.state()).toBe('unsaved');
    vi.advanceTimersByTime(1);
    expect(sent.map((save) => save.draft.name)).toEqual(['Welcome Bot']);
    expect(autosave.state()).toBe('saving');
  });

  it('says saved once the save comes back', () => {
    autosave.changed(draft('Welcome Bot'));
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    answer(sent[0]);
    expect(autosave.state()).toBe('saved');
  });

  it('keeps changes made during a save for the next one, so only one save is out at a time', () => {
    autosave.changed(draft('Welcome'));
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    autosave.changed(draft('Welcome Bot'));
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    expect(sent).toHaveLength(1);
    answer(sent[0]);
    expect(sent.map((save) => save.draft.name)).toEqual(['Welcome', 'Welcome Bot']);
  });

  it('saves waiting changes at once when asked to, and runs what was waiting after', () => {
    const published = vi.fn();
    autosave.changed(draft('Welcome Bot'));
    autosave.whenSaved(published, () => {});
    expect(sent).toHaveLength(1);
    expect(published).not.toHaveBeenCalled();
    answer(sent[0]);
    expect(published).toHaveBeenCalledOnce();
  });

  it('runs what was waiting straight away when everything is saved', () => {
    const published = vi.fn();
    autosave.whenSaved(published, () => {});
    expect(published).toHaveBeenCalledOnce();
    expect(sent).toHaveLength(0);
  });

  it('says why a save failed and drops what was waiting for it', () => {
    const published = vi.fn();
    const dropped = vi.fn();
    autosave.changed(draft(''));
    autosave.whenSaved(published, dropped);
    refuse(sent[0], 'Give your bot a name.');
    expect(autosave.state()).toBe('failed');
    expect(autosave.error()).toBe('Give your bot a name.');
    expect(dropped).toHaveBeenCalledOnce();
    expect(published).not.toHaveBeenCalled();
  });

  it('sends the changes again after a failed save, when the builder closes', () => {
    autosave.changed(draft('Welcome Bot'));
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    refuse(sent[0], 'Something went wrong.');
    autosave.flush();
    expect(sent).toHaveLength(2);
    answer(sent[1]);
    expect(autosave.error()).toBeNull();
  });

  it('sends unsaved changes at once when the builder closes', () => {
    autosave.changed(draft('Welcome Bot'));
    autosave.flush();
    expect(sent).toHaveLength(1);
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    expect(sent).toHaveLength(1);
  });
});

function draft(name: string): SaveFlowRequest {
  return { name, definition: EMPTY };
}

function recordSend(sent: Sent[], draft: SaveFlowRequest): Subject<void> {
  const reply = new Subject<void>();
  sent.push({ draft, reply });
  return reply;
}

function answer(save: Sent): void {
  save.reply.next();
  save.reply.complete();
}

function refuse(save: Sent, detail: string): void {
  save.reply.error(new HttpErrorResponse({ status: 400, error: { detail } }));
}

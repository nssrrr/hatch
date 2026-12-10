import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { Observable } from 'rxjs';
import { ProblemDetail } from '../shared/problem-detail';
import { SaveFlowRequest } from './flow.models';

// Saves once the builder has been quiet this long, so a drag or a sentence is one save, not fifty
export const AUTOSAVE_DELAY_MS = 800;

export type SaveState = 'saved' | 'unsaved' | 'saving' | 'failed';

type SendDraft = (draft: SaveFlowRequest) => Observable<unknown>;

interface AfterSave {
  saved: () => void;
  failed: () => void;
}

// Saves the builder's draft a quiet moment after the last change, one save at a time. Changes made while a save is out
// go in the next one, so the last change always wins. The builder page owns one and tells it about every change.
export class DraftAutosave {
  private readonly currentState = signal<SaveState>('saved');
  private readonly currentError = signal<string | null>(null);
  readonly state = this.currentState.asReadonly();
  // Why the last save failed, until a save works
  readonly error = this.currentError.asReadonly();

  private draft: SaveFlowRequest | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private saving = false;
  private dirty = false;
  private afterSave: AfterSave | undefined;

  constructor(private readonly send: SendDraft) {}

  changed(draft: SaveFlowRequest): void {
    this.draft = draft;
    this.dirty = true;
    this.currentState.set('unsaved');
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.save(), AUTOSAVE_DELAY_MS);
  }

  // Runs saved() once everything is saved: straight away when nothing is waiting, otherwise after a save that starts now
  // rather than after the quiet moment. A failed save calls failed() instead.
  whenSaved(saved: () => void, failed: () => void): void {
    clearTimeout(this.timer);
    this.afterSave = { saved, failed };
    if (this.saving) return;
    if (this.dirty) {
      this.save();
      return;
    }
    this.runAfterSave();
  }

  // Sends whatever is still unsaved at once, for when the builder closes
  flush(): void {
    clearTimeout(this.timer);
    if (this.dirty) this.save();
  }

  private save(): void {
    const draft = this.draft;
    if (!draft || this.saving) return;
    this.saving = true;
    this.dirty = false;
    this.currentState.set('saving');
    this.send(draft).subscribe({ next: () => this.saved(), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  private saved(): void {
    this.saving = false;
    this.currentError.set(null);
    if (this.dirty) {
      this.save();
      return;
    }
    this.currentState.set('saved');
    this.runAfterSave();
  }

  // The changes are still only in the browser, so they count as unsaved: the next change, whenSaved() or flush() sends
  // them again. Whatever was waiting for this save is dropped.
  private failed(failure: HttpErrorResponse): void {
    this.saving = false;
    this.dirty = true;
    this.currentState.set('failed');
    this.currentError.set(explain(failure));
    const waiting = this.afterSave;
    this.afterSave = undefined;
    waiting?.failed();
  }

  private runAfterSave(): void {
    const waiting = this.afterSave;
    this.afterSave = undefined;
    waiting?.saved();
  }
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't save your changes just now. Hatch will try again with your next change.";
}

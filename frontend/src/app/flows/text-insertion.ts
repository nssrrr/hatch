import { computed, Injectable, signal } from '@angular/core';

// Puts a token where a text box's cursor is: the inspector's MessageTextField
export type InsertToken = (token: string) => void;

// Lets the variables panel, on the other side of the builder, put a token in the text box the inspector shows. The text
// box registers while it's on screen; a text box keeps its cursor position after it loses the focus, so the token goes
// where the cursor was. One per builder page (FlowBuilderPage provides it).
@Injectable()
export class TextInsertion {
  private readonly target = signal<InsertToken | null>(null);

  readonly canInsert = computed(() => this.target() !== null);

  register(target: InsertToken): void {
    this.target.set(target);
  }

  // Only the target that's registered can let go, so a text box leaving can't drop the one that replaced it
  release(target: InsertToken): void {
    if (this.target() !== target) return;
    this.target.set(null);
  }

  insert(token: string): void {
    this.target()?.(token);
  }
}

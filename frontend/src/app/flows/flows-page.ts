import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { Flow, FlowSummary } from './flow.models';
import { FlowsService } from './flows.service';

// The workspace's bots as cards, and "Hatch a new bot", which asks for a name and opens the builder
@Component({
  selector: 'hatch-flows-page',
  imports: [DatePipe, Mascot, RouterLink],
  templateUrl: './flows-page.html',
  styleUrl: './flows-page.scss',
})
export class FlowsPage {
  private readonly flowsService = inject(FlowsService);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly nameField = viewChild<ElementRef<HTMLInputElement>>('nameField');

  protected readonly flows = this.flowsService.flows();
  protected readonly naming = signal(false);
  protected readonly hatching = signal(false);
  protected readonly hatchError = signal<string | null>(null);

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly flowList = computed(() => (this.flows.hasValue() ? this.flows.value() : []));
  protected readonly noFlows = computed(() => this.flows.status() === 'resolved' && this.flowList().length === 0);
  protected readonly hasFlows = computed(() => this.flowList().length > 0);
  // The empty state has its own hatch button, and the name form replaces both
  protected readonly showsHatchButton = computed(() => !this.naming() && !this.noFlows());
  protected readonly showsEmptyState = computed(() => this.noFlows() && !this.naming());
  protected readonly loadFailed = computed(() => this.flows.error() !== undefined);
  protected readonly hatchLabel = computed(() => (this.hatching() ? 'Hatching…' : 'Hatch'));

  protected startNaming(): void {
    this.hatchError.set(null);
    this.naming.set(true);
    afterNextRender(() => this.nameField()?.nativeElement.focus(), { injector: this.injector });
  }

  protected liveLabel(flow: FlowSummary): string {
    return flow.live ? 'Live' : 'Draft';
  }

  protected cancelNaming(): void {
    this.naming.set(false);
  }

  protected hatch(event: Event, name: string): void {
    event.preventDefault();
    if (this.hatching()) return;
    this.hatching.set(true);
    this.hatchError.set(null);
    this.flowsService.hatch(name).subscribe({ next: (flow) => this.hatched(flow), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  private hatched(flow: Flow): void {
    this.hatching.set(false);
    this.router.navigate(['/flows', flow.id]);
  }

  private failed(failure: HttpErrorResponse): void {
    this.hatching.set(false);
    this.hatchError.set(explain(failure));
  }
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't hatch your bot just now. Try again in a minute.";
}

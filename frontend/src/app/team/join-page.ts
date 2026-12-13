import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { WorkspaceService } from '../workspace/workspace.service';
import { InvitePreview, JoinedWorkspace } from './team.models';
import { TeamService } from './team.service';

const EMAIL_NOT_CONFIRMED = 'email-not-confirmed';

// Where an invite link lands: /join#<token>. The token sits after the #, so no server ever sees it in a URL. The guard
// has already signed the visitor in (and brought them back here). Joining switches to the new workspace.
@Component({
  selector: 'hatch-join-page',
  imports: [Mascot, RouterLink],
  templateUrl: './join-page.html',
  styleUrl: './join-page.scss',
})
export class JoinPage {
  private readonly team = inject(TeamService);
  private readonly auth = inject(AuthService);
  private readonly workspaces = inject(WorkspaceService);
  private readonly router = inject(Router);
  private readonly token = inject(ActivatedRoute).snapshot.fragment ?? '';

  protected readonly preview = signal<InvitePreview | null>(null);
  protected readonly problem = signal<string | null>(null);
  protected readonly joining = signal(false);
  // A session from before email confirmation was switched on (018): signing in again is how Keycloak asks for it
  protected readonly emailNotConfirmed = signal(false);
  protected readonly problemTitle = computed(() => (this.emailNotConfirmed() ? 'Confirm your email first' : 'This invite can’t be used'));

  protected readonly signedInAs = computed(() => this.auth.user()?.email ?? '');
  protected readonly forSomeoneElse = computed(() => this.preview()?.email.toLowerCase() !== this.signedInAs().toLowerCase());
  protected readonly loading = computed(() => this.preview() === null && this.problem() === null);
  protected readonly joinLabel = computed(() => (this.joining() ? 'Joining…' : 'Join workspace'));

  constructor() {
    if (!this.token) {
      this.problem.set('This invite link is incomplete. Copy the whole link from the message you were sent.');
      return;
    }
    this.team.lookup(this.token).subscribe({ next: (preview) => this.preview.set(preview), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  protected join(): void {
    this.joining.set(true);
    this.team.accept(this.token).subscribe({ next: (joined) => void this.joined(joined), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  protected signOut(): void {
    this.auth.signOut();
  }

  private async joined(joined: JoinedWorkspace): Promise<void> {
    await this.auth.refreshUser();
    this.workspaces.select(joined.workspaceId);
    await this.router.navigateByUrl('/dashboard');
  }

  private failed(failure: HttpErrorResponse): void {
    const problem = failure.error as ProblemDetail | null;
    this.joining.set(false);
    this.preview.set(null);
    this.emailNotConfirmed.set(problem?.code === EMAIL_NOT_CONFIRMED);
    this.problem.set(explain(problem));
  }
}

function explain(problem: ProblemDetail | null): string {
  const detail = problem?.detail;
  if (detail) return detail;
  return "Couldn't open this invite just now. Try again in a minute.";
}

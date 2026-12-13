import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { ProblemDetail } from '../shared/problem-detail';
import { WorkspaceService } from '../workspace/workspace.service';
import { InviteReady } from './invite-ready';
import { inviteRows, MemberRow, memberRows } from './team-display';
import { TeamInviteItem } from './team-invite-item';
import { TeamMemberItem } from './team-member-item';
import { Invite, NewInvite } from './team.models';
import { TeamService } from './team.service';

const NOT_FOUND = 404;

// Settings' Team card: who is on the team, who is invited, and for the owner, inviting by email, revoking and removing.
// Hatch sends no email: the owner gets a one-time link to send. Members see the same lists, and can leave.
@Component({
  selector: 'hatch-team-card',
  imports: [InviteReady, TeamInviteItem, TeamMemberItem],
  templateUrl: './team-card.html',
  styleUrl: './team-card.scss',
})
export class TeamCard {
  private readonly team = inject(TeamService);
  private readonly auth = inject(AuthService);
  private readonly workspaces = inject(WorkspaceService);
  private readonly router = inject(Router);

  protected readonly members = this.team.members();
  protected readonly invites = this.team.invites();

  protected readonly email = signal('');
  protected readonly inviting = signal(false);
  protected readonly busyInviteId = signal<string | null>(null);
  protected readonly busyUserId = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly created = signal<NewInvite | null>(null);

  private readonly currentRole = computed(() => this.auth.user()?.workspaces.find((workspace) => workspace.id === this.workspaces.currentId())?.role);
  protected readonly isOwner = computed(() => this.currentRole() === 'OWNER');
  protected readonly canInvite = computed(() => this.email().trim() !== '' && !this.inviting());
  protected readonly inviteLabel = computed(() => (this.inviting() ? 'Inviting…' : 'Invite'));

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly memberList = computed(() => memberRows(this.members.hasValue() ? this.members.value() : [], this.auth.user()?.id, this.isOwner()));
  protected readonly inviteList = computed(() => inviteRows(this.invites.hasValue() ? this.invites.value() : []));
  protected readonly cantLoad = computed(() => this.members.error() !== undefined || this.invites.error() !== undefined);

  protected updateEmail(event: Event): void {
    this.email.set((event.target as HTMLInputElement).value);
  }

  protected invite(event: SubmitEvent): void {
    event.preventDefault();
    if (!this.canInvite()) return;
    this.inviting.set(true);
    this.error.set(null);
    this.team.invite(this.email().trim()).subscribe({ next: (created) => this.invitedFromForm(created), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  // A new link for the same address: the old one stops working. The form is left alone: it may hold another address.
  protected newLink(invite: Invite): void {
    this.busyInviteId.set(invite.id);
    this.error.set(null);
    this.team.invite(invite.email).subscribe({ next: (created) => this.issued(created), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  protected revoke(invite: Invite): void {
    this.busyInviteId.set(invite.id);
    this.error.set(null);
    this.team.revoke(invite.id).subscribe({ next: () => this.revoked(invite), error: (failure: HttpErrorResponse) => this.unlessGone(failure, () => this.revoked(invite)) });
  }

  // Removing someone, or with yourself, leaving
  protected takeOff(member: MemberRow): void {
    this.busyUserId.set(member.userId);
    this.error.set(null);
    this.team.remove(member.userId).subscribe({ next: () => this.takenOff(member), error: (failure: HttpErrorResponse) => this.unlessGone(failure, () => this.takenOff(member)) });
  }

  private invitedFromForm(created: NewInvite): void {
    this.email.set('');
    this.issued(created);
  }

  private issued(created: NewInvite): void {
    this.inviting.set(false);
    this.busyInviteId.set(null);
    this.created.set(created);
    this.invites.reload();
  }

  private revoked(invite: Invite): void {
    this.busyInviteId.set(null);
    if (this.created()?.invite.id === invite.id) this.created.set(null);
    this.invites.reload();
  }

  private takenOff(member: MemberRow): void {
    this.busyUserId.set(null);
    if (member.isYou) {
      void this.leftWorkspace();
      return;
    }
    this.members.reload();
  }

  // The workspace they left is gone from /api/me, so this lands them in their own
  private async leftWorkspace(): Promise<void> {
    await this.auth.refreshUser();
    this.workspaces.selectRememberedOrPersonal(this.auth.user()?.workspaces ?? []);
    await this.router.navigateByUrl('/dashboard');
  }

  // Gone already (used, removed or revoked in another tab) is what was wanted anyway
  private unlessGone(failure: HttpErrorResponse, done: () => void): void {
    if (failure.status === NOT_FOUND) {
      done();
      return;
    }
    this.failed(failure);
  }

  private failed(failure: HttpErrorResponse): void {
    this.inviting.set(false);
    this.busyInviteId.set(null);
    this.busyUserId.set(null);
    this.error.set(explain(failure));
  }
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't change the team just now. Try again in a minute.";
}

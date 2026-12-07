import { effect, inject, Injectable } from '@angular/core';
import { Observable, Subject } from 'rxjs';
import { WorkspaceService } from '../workspace/workspace.service';

// After a dropped socket, wait 1 s, then 2 s, 4 s… up to 30 s
export const FIRST_RETRY_MS = 1000;
export const LONGEST_RETRY_MS = 30_000;

// What the inbox socket says: a conversation changed (a message arrived, a reply moved on). Each time the socket opens,
// anything may have changed while it was closed, so it asks for a catch-up too.
export type InboxChange = { kind: 'conversation'; conversationId: string } | { kind: 'catch-up' };

// What inbox-service sends over the socket, as JSON
interface InboxPush {
  conversationId: string;
}

// The app's one WebSocket, to the current workspace's inbox. It only carries conversation IDs: features reload what
// changed over REST. It reconnects by itself, and moves to the new workspace when the user switches.
@Injectable({ providedIn: 'root' })
export class LiveUpdates {
  private readonly workspace = inject(WorkspaceService);
  private readonly inbox = new Subject<InboxChange>();
  private socket: WebSocket | null = null;
  private retryTimer: ReturnType<typeof setTimeout> | undefined;
  private failedAttempts = 0;

  constructor() {
    effect(() => this.switchTo(this.workspace.currentId()));
  }

  inboxChanges(): Observable<InboxChange> {
    return this.inbox.asObservable();
  }

  private switchTo(workspaceId: string | null): void {
    this.failedAttempts = 0;
    this.connect(workspaceId);
  }

  private connect(workspaceId: string | null): void {
    this.disconnect();
    if (!workspaceId) return;
    const socket = new WebSocket(socketUrl(workspaceId));
    socket.addEventListener('open', () => this.opened());
    socket.addEventListener('message', (event: MessageEvent<string>) => this.received(event.data));
    socket.addEventListener('close', () => this.closed(socket, workspaceId));
    this.socket = socket;
  }

  // Forgets the socket before closing it, so its close isn't taken for a drop
  private disconnect(): void {
    clearTimeout(this.retryTimer);
    const socket = this.socket;
    this.socket = null;
    socket?.close();
  }

  private opened(): void {
    this.failedAttempts = 0;
    this.inbox.next({ kind: 'catch-up' });
  }

  private received(data: string): void {
    const push = JSON.parse(data) as InboxPush;
    this.inbox.next({ kind: 'conversation', conversationId: push.conversationId });
  }

  private closed(socket: WebSocket, workspaceId: string): void {
    if (socket !== this.socket) return;
    this.socket = null;
    const wait = Math.min(FIRST_RETRY_MS * 2 ** this.failedAttempts, LONGEST_RETRY_MS);
    this.failedAttempts++;
    this.retryTimer = setTimeout(() => this.connect(workspaceId), wait);
  }
}

// Browsers can't set headers on a WebSocket, so the workspace goes in the query. The gateway checks it like the header.
function socketUrl(workspaceId: string): string {
  const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${protocol}//${location.host}/ws/inbox?workspace=${encodeURIComponent(workspaceId)}`;
}

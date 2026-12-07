import { TestBed } from '@angular/core/testing';
import { WorkspaceService } from '../workspace/workspace.service';
import { FIRST_RETRY_MS, InboxChange, LiveUpdates } from './live-updates';

// Stands in for the browser's WebSocket. The test plays the server: it opens, pushes and drops each socket.
class FakeSocket {
  static created: FakeSocket[] = [];
  private readonly listeners = new Map<string, (event: unknown) => void>();
  closed = false;

  constructor(readonly url: string) {
    FakeSocket.created.push(this);
  }

  addEventListener(type: string, listener: (event: unknown) => void): void {
    this.listeners.set(type, listener);
  }

  close(): void {
    this.closed = true;
    this.listeners.get('close')?.({});
  }

  open(): void {
    this.listeners.get('open')?.({});
  }

  push(data: string): void {
    this.listeners.get('message')?.({ data });
  }

  drop(): void {
    this.listeners.get('close')?.({});
  }
}

describe('LiveUpdates', () => {
  let changes: InboxChange[];

  beforeEach(() => {
    FakeSocket.created = [];
    vi.stubGlobal('WebSocket', FakeSocket);
    TestBed.inject(WorkspaceService).select('workspace-1');
    changes = [];
    TestBed.inject(LiveUpdates).inboxChanges().subscribe((change) => changes.push(change));
    TestBed.tick();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
    localStorage.clear();
  });

  it('opens one socket to the current workspace’s inbox', () => {
    expect(FakeSocket.created).toHaveLength(1);
    expect(FakeSocket.created[0].url).toMatch(/^ws:\/\/[^/]+\/ws\/inbox\?workspace=workspace-1$/);
  });

  it('says which conversation changed', () => {
    FakeSocket.created[0].push('{"conversationId":"c1"}');
    expect(changes).toEqual([{ kind: 'conversation', conversationId: 'c1' }]);
  });

  it('asks for a catch-up each time the socket opens', () => {
    FakeSocket.created[0].open();
    expect(changes).toEqual([{ kind: 'catch-up' }]);
  });

  it('reconnects after a drop, waiting longer each time', () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    FakeSocket.created[0].drop();
    vi.advanceTimersByTime(FIRST_RETRY_MS);
    expect(FakeSocket.created).toHaveLength(2);
    FakeSocket.created[1].drop();
    vi.advanceTimersByTime(FIRST_RETRY_MS);
    expect(FakeSocket.created).toHaveLength(2);
    vi.advanceTimersByTime(FIRST_RETRY_MS);
    expect(FakeSocket.created).toHaveLength(3);
  });

  it('moves to the new workspace’s socket when the user switches', () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    TestBed.inject(WorkspaceService).select('workspace-2');
    TestBed.tick();
    vi.advanceTimersByTime(60_000);
    expect(FakeSocket.created[0].closed).toBe(true);
    expect(FakeSocket.created).toHaveLength(2);
    expect(FakeSocket.created[1].url).toContain('workspace=workspace-2');
  });
});

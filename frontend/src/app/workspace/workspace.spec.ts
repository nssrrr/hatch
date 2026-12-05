import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { WorkspaceSummary } from './workspace.models';
import { WORKSPACE_HEADER, workspaceInterceptor } from './workspace.interceptor';
import { WorkspaceService } from './workspace.service';

const PERSONAL: WorkspaceSummary = { id: 'personal', name: "Demo's workspace", role: 'OWNER' };
const SHOP: WorkspaceSummary = { id: 'shop', name: 'The Shop', role: 'MEMBER' };

describe('Current workspace', () => {
  let workspaces: WorkspaceService;
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    workspaces = TestBed.inject(WorkspaceService);
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  it('starts in the personal workspace', () => {
    workspaces.selectRememberedOrPersonal([PERSONAL, SHOP]);
    expect(workspaces.currentId()).toBe('personal');
  });

  it('keeps the workspace chosen last time while the user still belongs to it', () => {
    workspaces.select('shop');
    workspaces.selectRememberedOrPersonal([PERSONAL, SHOP]);
    expect(workspaces.currentId()).toBe('shop');
    expect(localStorage.getItem('hatch-workspace')).toBe('shop');
  });

  it('falls back to the personal workspace when the remembered one is not theirs', () => {
    workspaces.select('someone-elses');
    workspaces.selectRememberedOrPersonal([PERSONAL]);
    expect(workspaces.currentId()).toBe('personal');
  });

  it('sends the current workspace with API calls', () => {
    workspaces.select('shop');
    http.get('/api/flows').subscribe();
    expect(backend.expectOne('/api/flows').request.headers.get(WORKSPACE_HEADER)).toBe('shop');
  });

  it('does not send it anywhere but the API', () => {
    workspaces.select('shop');
    http.get('/assets/config.json').subscribe();
    expect(backend.expectOne('/assets/config.json').request.headers.has(WORKSPACE_HEADER)).toBe(false);
  });
});

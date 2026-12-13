import { Routes } from '@angular/router';
import { signedInGuard } from './auth/signed-in.guard';

// The status page is public, so it works while signed out or when login is down.
// Every section lives under one guarded parent, so a new section is protected by default.
// Each page is its own chunk, loaded the first time it's opened, so the first download stays small. A new section
// should load the same way.
// A route with `collapseSidebar` opens with the rail folded to icons, to give its page the room.
// `join` is where invite links land (/join#<token>); it's guarded too, so a signed-out visitor signs in and comes back.
export const routes: Routes = [
  { path: 'status', title: 'Status | Hatch', loadComponent: () => import('./status/status-page').then((m) => m.StatusPage) },
  {
    path: '',
    canActivate: [signedInGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', title: 'Dashboard | Hatch', loadComponent: () => import('./dashboard/dashboard-page').then((m) => m.DashboardPage) },
      { path: 'flows', title: 'Flows | Hatch', loadComponent: () => import('./flows/flows-page').then((m) => m.FlowsPage) },
      { path: 'flows/:id', title: 'Flow builder | Hatch', data: { collapseSidebar: true }, loadComponent: () => import('./flows/flow-builder-page').then((m) => m.FlowBuilderPage) },
      { path: 'inbox', title: 'Inbox | Hatch', loadComponent: () => import('./inbox/inbox-page').then((m) => m.InboxPage) },
      { path: 'templates', title: 'Templates | Hatch', loadComponent: () => import('./templates/templates-page').then((m) => m.TemplatesPage) },
      { path: 'settings', title: 'Settings | Hatch', loadComponent: () => import('./settings/settings-page').then((m) => m.SettingsPage) },
      { path: 'join', title: 'Join a workspace | Hatch', loadComponent: () => import('./team/join-page').then((m) => m.JoinPage) },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];

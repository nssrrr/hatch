import { Routes } from '@angular/router';
import { signedInGuard } from './auth/signed-in.guard';
import { ComingSoonPage } from './coming-soon/coming-soon-page';
import { SettingsPage } from './settings/settings-page';
import { StatusPage } from './status/status-page';

// The status page is public, so it works while signed out or when login is down.
// Every section lives under one guarded parent, so a new section is protected by default.
export const routes: Routes = [
  { path: 'status', title: 'Status | Hatch', component: StatusPage },
  {
    path: '',
    canActivate: [signedInGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', title: 'Dashboard | Hatch', component: ComingSoonPage, data: { pageTitle: 'Dashboard', heading: 'Your nest is quiet', body: 'When your bots start chatting, their activity, streaks and badges show up here.' } },
      { path: 'flows', title: 'Flows | Hatch', component: ComingSoonPage, data: { pageTitle: 'Flows', heading: 'No bots hatched yet', body: 'Flows are the conversations your bots follow. You will build them here by dragging steps into place.' } },
      { path: 'inbox', title: 'Inbox | Hatch', component: ComingSoonPage, data: { pageTitle: 'Inbox', heading: 'No chats yet', body: 'Connect your WhatsApp Business account and your customers’ conversations appear here as they happen.' } },
      { path: 'templates', title: 'Templates | Hatch', component: ComingSoonPage, data: { pageTitle: 'Templates', heading: 'No templates yet', body: 'Your approved WhatsApp templates will sync here, ready to use in flows and chats.' } },
      { path: 'settings', title: 'Settings | Hatch', component: SettingsPage },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];

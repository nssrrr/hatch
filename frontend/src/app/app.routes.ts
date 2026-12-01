import { Routes } from '@angular/router';
import { ComingSoonPage } from './coming-soon/coming-soon-page';
import { StatusPage } from './status/status-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  { path: 'dashboard', title: 'Dashboard | Hatch', component: ComingSoonPage, data: { pageTitle: 'Dashboard', heading: 'Your nest is quiet', body: 'When your bots start chatting, their activity, streaks and badges show up here.' } },
  { path: 'flows', title: 'Flows | Hatch', component: ComingSoonPage, data: { pageTitle: 'Flows', heading: 'No bots hatched yet', body: 'Flows are the conversations your bots follow. You will build them here by dragging steps into place.' } },
  { path: 'inbox', title: 'Inbox | Hatch', component: ComingSoonPage, data: { pageTitle: 'Inbox', heading: 'No chats yet', body: 'Connect your WhatsApp Business account and your customers’ conversations appear here as they happen.' } },
  { path: 'templates', title: 'Templates | Hatch', component: ComingSoonPage, data: { pageTitle: 'Templates', heading: 'No templates yet', body: 'Your approved WhatsApp templates will sync here, ready to use in flows and chats.' } },
  { path: 'settings', title: 'Settings | Hatch', component: ComingSoonPage, data: { pageTitle: 'Settings', heading: 'Nothing to set up yet', body: 'Your workspace, team and connected numbers will be managed here.' } },
  { path: 'status', title: 'Status | Hatch', component: StatusPage },
  { path: '**', redirectTo: 'dashboard' },
];

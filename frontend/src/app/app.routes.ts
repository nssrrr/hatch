import { Routes } from '@angular/router';
import { signedInGuard } from './auth/signed-in.guard';
import { ComingSoonPage } from './coming-soon/coming-soon-page';
import { FlowBuilderPage } from './flows/flow-builder-page';
import { FlowsPage } from './flows/flows-page';
import { InboxPage } from './inbox/inbox-page';
import { SettingsPage } from './settings/settings-page';
import { StatusPage } from './status/status-page';
import { TemplatesPage } from './templates/templates-page';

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
      { path: 'flows', title: 'Flows | Hatch', component: FlowsPage },
      { path: 'flows/:id', title: 'Flow builder | Hatch', component: FlowBuilderPage },
      { path: 'inbox', title: 'Inbox | Hatch', component: InboxPage },
      { path: 'templates', title: 'Templates | Hatch', component: TemplatesPage },
      { path: 'settings', title: 'Settings | Hatch', component: SettingsPage },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];

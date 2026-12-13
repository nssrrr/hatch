import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, firstValueFrom, Observable, of, throwError } from 'rxjs';
import { WorkspaceService } from '../workspace/workspace.service';
import { Me } from './auth.models';

// The gateway runs the Keycloak login and keeps the tokens. The app only ever holds the gateway's session cookie.
export const SIGN_IN_URL = '/api/auth/login/keycloak';
export const SIGN_OUT_URL = '/api/auth/logout';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly workspaces = inject(WorkspaceService);
  private readonly currentUser = signal<Me | null>(null);
  readonly user = this.currentUser.asReadonly();

  // Resolves to null when nobody is signed in. Any other failure is a real error and is passed on.
  async loadUser(): Promise<Me | null> {
    const known = this.currentUser();
    if (known) return known;
    const user = await firstValueFrom(this.http.get<Me>('/api/me').pipe(catchError(nullWhenSignedOut)));
    this.currentUser.set(user);
    if (user) this.workspaces.selectRememberedOrPersonal(user.workspaces);
    return user;
  }

  // After joining or leaving a workspace, the list of workspaces has changed
  async refreshUser(): Promise<void> {
    this.currentUser.set(await firstValueFrom(this.http.get<Me>('/api/me')));
  }

  signIn(): void {
    window.location.assign(SIGN_IN_URL);
  }

  // A real form POST, so the browser follows the gateway's redirect to Keycloak's logout and back to the app
  signOut(): void {
    const form = document.createElement('form');
    form.method = 'POST';
    form.action = SIGN_OUT_URL;
    form.append(hiddenField('_csrf', readCookie('XSRF-TOKEN')));
    document.body.append(form);
    form.submit();
  }
}

function nullWhenSignedOut(error: HttpErrorResponse): Observable<null> {
  if (error.status === 401) return of(null);
  return throwError(() => error);
}

function hiddenField(name: string, value: string): HTMLInputElement {
  const field = document.createElement('input');
  field.type = 'hidden';
  field.name = name;
  field.value = value;
  return field;
}

function readCookie(name: string): string {
  const prefix = `${name}=`;
  const cookie = document.cookie.split('; ').find((part) => part.startsWith(prefix));
  return decodeURIComponent(cookie?.slice(prefix.length) ?? '');
}

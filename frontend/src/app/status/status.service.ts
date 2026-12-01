import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of, timeout } from 'rxjs';
import { HealthResponse, ServiceState } from './status.models';

// Shorter than the page's 5 second refresh, so slow checks never pile up
export const CHECK_TIMEOUT_MS = 4000;

@Injectable({ providedIn: 'root' })
export class StatusService {
  private readonly http = inject(HttpClient);

  // Any failed or slow call counts as down: the service is unreachable, or the gateway couldn't reach it.
  check(serviceId: string): Observable<ServiceState> {
    return this.http.get<HealthResponse>(`/api/status/${serviceId}`).pipe(timeout(CHECK_TIMEOUT_MS), map(toState), catchError(() => of<ServiceState>('down')));
  }
}

function toState(response: HealthResponse): ServiceState {
  return response.status === 'UP' ? 'up' : 'down';
}

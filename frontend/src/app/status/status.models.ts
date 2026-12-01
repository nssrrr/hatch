export type ServiceState = 'checking' | 'up' | 'down';

export interface HatchService {
  id: string;
  name: string;
  job: string;
}

export interface ServiceStatus extends HatchService {
  state: ServiceState;
}

// What Spring Boot Actuator returns from /actuator/health, via the gateway's /api/status/<id> routes
export interface HealthResponse {
  status: string;
}

export const HATCH_SERVICES: HatchService[] = [
  { id: 'gateway', name: 'Gateway', job: 'The front door for every request' },
  { id: 'platform', name: 'Platform', job: 'Accounts, workspaces and flows' },
  { id: 'connector', name: 'WhatsApp connector', job: 'Talks to Meta' },
  { id: 'engine', name: 'Flow engine', job: 'Runs your bots' },
  { id: 'inbox', name: 'Inbox', job: 'Keeps your chats live' },
];

import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { Mascot, MascotPose } from '../shared/mascot/mascot';
import { HATCH_SERVICES, ServiceState, ServiceStatus } from './status.models';
import { StatusService } from './status.service';

const REFRESH_EVERY_MS = 5000;

const POSES: Record<ServiceState, MascotPose> = { checking: 'egg', up: 'hatched', down: 'cracked' };

const STATE_LABELS: Record<ServiceState, string> = { checking: 'Checking', up: 'Running', down: 'Not responding' };

@Component({
  selector: 'hatch-status-page',
  imports: [Mascot],
  templateUrl: './status-page.html',
  styleUrl: './status-page.scss',
})
export class StatusPage {
  private readonly statusService = inject(StatusService);
  protected readonly services = signal<ServiceStatus[]>(HATCH_SERVICES.map((service) => ({ ...service, state: 'checking' })));
  protected readonly summary = computed(() => summarise(this.services()));
  protected readonly poses = POSES;
  protected readonly stateLabels = STATE_LABELS;

  constructor() {
    this.checkAll();
    const refresh = setInterval(() => this.checkAll(), REFRESH_EVERY_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(refresh));
  }

  private checkAll(): void {
    for (const service of HATCH_SERVICES) {
      this.statusService.check(service.id).subscribe((state) => this.setState(service.id, state));
    }
  }

  private setState(serviceId: string, state: ServiceState): void {
    this.services.update((services) => services.map((service) => (service.id === serviceId ? { ...service, state } : service)));
  }
}

function summarise(services: ServiceStatus[]): string {
  const down = services.filter((service) => service.state === 'down').length;
  if (down > 0) return `${down} of ${services.length} parts aren't responding.`;
  const checking = services.some((service) => service.state === 'checking');
  if (checking) return 'Checking each part of Hatch…';
  return "Everything's running.";
}

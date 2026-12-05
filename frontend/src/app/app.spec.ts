import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [App], providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
  });

  it('links to every section and the status page', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const labels = Array.from(element.querySelectorAll('.nav-link'), (link) => link.textContent?.trim());
    expect(labels).toEqual(['Dashboard', 'Flows', 'Inbox', 'Templates', 'Settings', 'Status']);
  });

  it('switches between light and dark mode', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const toggle = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.theme-toggle');
    const before = document.documentElement.dataset['theme'];
    toggle?.click();
    await fixture.whenStable();
    expect(document.documentElement.dataset['theme']).not.toBe(before);
  });
});

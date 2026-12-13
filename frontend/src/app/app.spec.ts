import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';

@Component({ template: '' })
class BlankPage {}

const sidebarTestRoutes = [
  { path: 'builder', data: { collapseSidebar: true }, component: BlankPage },
  { path: 'other', component: BlankPage },
];

function isCollapsed(element: HTMLElement): boolean {
  return element.querySelector('.shell')?.classList.contains('is-collapsed') ?? false;
}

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

describe('App sidebar', () => {
  beforeEach(async () => {
    localStorage.removeItem('hatch-sidebar-collapsed');
    await TestBed.configureTestingModule({ imports: [App], providers: [provideRouter(sidebarTestRoutes), provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
  });

  it('collapses and expands with the toggle', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const toggle = element.querySelector<HTMLButtonElement>('.sidebar-toggle');
    toggle?.click();
    await fixture.whenStable();
    expect(isCollapsed(element)).toBe(true);
    toggle?.click();
    await fixture.whenStable();
    expect(isCollapsed(element)).toBe(false);
  });

  it('remembers a collapsed sidebar on the next page', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('.sidebar-toggle')?.click();
    await TestBed.inject(Router).navigateByUrl('/other');
    await fixture.whenStable();
    expect(isCollapsed(element)).toBe(true);
  });

  it('collapses on a page that asks for room', async () => {
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/builder');
    await fixture.whenStable();
    expect(isCollapsed(fixture.nativeElement as HTMLElement)).toBe(true);
  });

  it('opens again after leaving that page, unless it was collapsed before', async () => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/builder');
    await router.navigateByUrl('/other');
    await fixture.whenStable();
    expect(isCollapsed(fixture.nativeElement as HTMLElement)).toBe(false);
  });

  it('keeps an expand on that page to that visit', async () => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/builder');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('.sidebar-toggle')?.click();
    await router.navigateByUrl('/builder?again');
    await fixture.whenStable();
    expect(isCollapsed(element)).toBe(true);
  });
});

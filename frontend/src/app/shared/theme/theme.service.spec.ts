import { TestBed } from '@angular/core/testing';
import { SIGN_IN_THEME_COOKIE, ThemeService } from './theme.service';

describe('ThemeService', () => {
  afterEach(() => {
    localStorage.clear();
    document.cookie = `${SIGN_IN_THEME_COOKIE}=; Path=/; Max-Age=0`;
  });

  it('shares a picked theme with the sign-in pages', () => {
    const theme = TestBed.inject(ThemeService);
    theme.toggle();
    expect(signInTheme()).toBe(theme.isDark() ? 'dark' : 'light');
  });

  it('shares a theme picked on an earlier visit', () => {
    localStorage.setItem('hatch-theme', 'dark');
    TestBed.inject(ThemeService);
    expect(signInTheme()).toBe('dark');
  });

  it('shares nothing while the theme follows the device', () => {
    TestBed.inject(ThemeService);
    expect(signInTheme()).toBeUndefined();
  });
});

function signInTheme(): string | undefined {
  const prefix = `${SIGN_IN_THEME_COOKIE}=`;
  const cookie = document.cookie.split('; ').find((part) => part.startsWith(prefix));
  return cookie?.slice(prefix.length);
}

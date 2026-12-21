import { render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { BackendProvider } from '../../backend/BackendContext';
import { createDemoBackend } from '../../backend/demoBackend';
import i18n from '../../i18n';
import DemoTag, { isStagingLocation } from './DemoTag';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderTag(mode: 'demo' | 'live', tone: 'default' | 'on-ink' = 'default') {
  const backend = { ...createDemoBackend({ latencyMs: 0 }), mode };
  return render(
    <BackendProvider backend={backend}>
      <DemoTag tone={tone} />
    </BackendProvider>,
  );
}

describe('isStagingLocation', () => {
  it('detects staging by port 8443 or staging subdomain', () => {
    expect(isStagingLocation({ hostname: 'deti-tqs-10.ua.pt', port: '8443' })).toBe(true);
    expect(isStagingLocation({ hostname: 'staging.riaride.example', port: '' })).toBe(true);
  });

  it('returns false for production and local dev', () => {
    expect(isStagingLocation({ hostname: 'deti-tqs-10.ua.pt', port: '' })).toBe(false);
    expect(isStagingLocation({ hostname: 'deti-tqs-10.ua.pt', port: '443' })).toBe(false);
    expect(isStagingLocation({ hostname: 'localhost', port: '5173' })).toBe(false);
  });
});

describe('DemoTag', () => {
  it('shows Demo when running on the demo backend', () => {
    renderTag('demo');

    expect(screen.getByText('Demo')).toBeInTheDocument();
    expect(screen.queryByText('Staging')).not.toBeInTheDocument();
  });

  it('shows Staging when running live on port 8443', () => {
    vi.stubGlobal('location', { hostname: 'deti-tqs-10.ua.pt', port: '8443' });
    renderTag('live', 'on-ink');

    expect(screen.getByText('Staging')).toHaveClass('demo-tag-staging', 'demo-tag-on-ink');
  });

  it('shows nothing when running live on production', () => {
    vi.stubGlobal('location', { hostname: 'deti-tqs-10.ua.pt', port: '' });
    const { container } = renderTag('live');

    expect(container).toBeEmptyDOMElement();
  });
});

import type { Config } from 'tailwindcss';

// The palette is closed on purpose: every colour in the UI comes from here,
// so screens cannot drift into one-off shades.
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    colors: {
      transparent: 'transparent',
      current: 'currentColor',
      white: '#ffffff',
      base: '#09090b',
      elevated: '#18181b',
      panel: '#27272a',
      line: {
        DEFAULT: '#3f3f46',
        strong: '#52525b',
      },
      fg: {
        DEFAULT: '#fafafa',
        secondary: '#a1a1aa',
        muted: '#71717a',
      },
      healthy: '#10b981',
      degraded: '#f59e0b',
      down: '#ef4444',
      interactive: '#3b82f6',
      chart: '#8b5cf6',
    },
    fontFamily: {
      sans: ['Inter', 'ui-sans-serif', 'system-ui', 'sans-serif'],
      mono: ['"JetBrains Mono"', 'ui-monospace', 'SFMono-Regular', 'monospace'],
    },
    fontWeight: {
      normal: '400',
      medium: '500',
      semibold: '600',
    },
    extend: {
      borderRadius: {
        card: '8px',
        tooltip: '6px',
      },
      width: {
        sidebar: '240px',
      },
      spacing: {
        sidebar: '240px',
      },
      transitionDuration: {
        page: '150ms',
        hover: '200ms',
        status: '300ms',
      },
      keyframes: {
        'fade-in': {
          from: { opacity: '0' },
          to: { opacity: '1' },
        },
        'tooltip-in': {
          from: { opacity: '0', transform: 'translateY(4px)' },
          to: { opacity: '1', transform: 'translateY(0)' },
        },
        shimmer: {
          from: { backgroundPosition: '-200% 0' },
          to: { backgroundPosition: '200% 0' },
        },
      },
      animation: {
        'fade-in': 'fade-in 150ms ease-out',
        'tooltip-in': 'tooltip-in 150ms ease-out',
        shimmer: 'shimmer 1.6s linear infinite',
      },
    },
  },
  plugins: [],
} satisfies Config;

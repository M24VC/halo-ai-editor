import { h, type FunctionalComponent } from 'vue'

type IconChild = [tag: string, attrs: Record<string, string | number>]

function createStrokeIcon(children: IconChild[]): FunctionalComponent {
  return (_props, { attrs }) =>
    h(
      'svg',
      {
        xmlns: 'http://www.w3.org/2000/svg',
        viewBox: '0 0 24 24',
        width: '1em',
        height: '1em',
        fill: 'none',
        stroke: 'currentColor',
        'stroke-width': 1.8,
        'stroke-linecap': 'round',
        'stroke-linejoin': 'round',
        'aria-hidden': 'true',
        ...attrs,
      },
      children.map(([tag, childAttrs]) => h(tag, childAttrs))
    )
}

export const SparklesIcon = createStrokeIcon([
  ['path', { d: 'M12 3.5l1.35 4.15a3 3 0 0 0 1.95 1.95L19.45 11l-4.15 1.4a3 3 0 0 0-1.95 1.95L12 18.5l-1.35-4.15a3 3 0 0 0-1.95-1.95L4.55 11l4.15-1.4a3 3 0 0 0 1.95-1.95L12 3.5Z' }],
  ['path', { d: 'M19 3v3M17.5 4.5h3M5 17v3M3.5 18.5h3' }],
])

export const ArrowUpIcon = createStrokeIcon([
  ['path', { d: 'M12 19V5' }],
  ['path', { d: 'm5 12 7-7 7 7' }],
])

export const StopIcon = createStrokeIcon([
  ['rect', { x: 6, y: 6, width: 12, height: 12, rx: 2.5, fill: 'currentColor', stroke: 'none' }],
])

export const CloseIcon = createStrokeIcon([
  ['path', { d: 'M6 6l12 12M18 6 6 18' }],
])

export const RefreshIcon = createStrokeIcon([
  ['path', { d: 'M20 11a8 8 0 0 0-14.9-4M4 4v4h4' }],
  ['path', { d: 'M4 13a8 8 0 0 0 14.9 4M20 20v-4h-4' }],
])

export const CheckIcon = createStrokeIcon([
  ['path', { d: 'm5 12 4 4L19 6' }],
])

export const UndoIcon = createStrokeIcon([
  ['path', { d: 'M9 14 4 9l5-5' }],
  ['path', { d: 'M4 9h10a6 6 0 0 1 0 12h-3' }],
])

export const ChevronDownIcon = createStrokeIcon([
  ['path', { d: 'm6 9 6 6 6-6' }],
])

export const TextSelectIcon = createStrokeIcon([
  ['path', { d: 'M4 7V4h4M16 4h4v3M20 17v3h-4M8 20H4v-3' }],
  ['path', { d: 'M8 9h8M8 12h8M8 15h5' }],
])

export const DocumentIcon = createStrokeIcon([
  ['path', { d: 'M7 3h7l4 4v14H7z' }],
  ['path', { d: 'M14 3v5h5M10 13h5M10 17h5' }],
])

export const AlertCircleIcon = createStrokeIcon([
  ['circle', { cx: 12, cy: 12, r: 9 }],
  ['path', { d: 'M12 8v5M12 16h.01' }],
])

export const WandIcon = createStrokeIcon([
  ['path', { d: 'm15 4 5 5L8 21H3v-5L15 4Z' }],
  ['path', { d: 'm13 6 5 5M6 4v3M4.5 5.5h3M19 16v3M17.5 17.5h3' }],
])

export const ImageIcon = createStrokeIcon([
  ['rect', { x: 3, y: 4, width: 18, height: 16, rx: 2.5 }],
  ['circle', { cx: 8.5, cy: 9.5, r: 1.5 }],
  ['path', { d: 'm4 17 5-5 4 4 2-2 5 4' }],
  ['path', { d: 'M18 2.5v3M16.5 4h3' }],
])

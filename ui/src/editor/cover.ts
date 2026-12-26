import type { Editor } from '@halo-dev/richtext-editor'

type CoverUpdateHandler = ((value: string) => void) | Array<(value: string) => void>

interface VueComponentInternalInstance {
  props?: Record<string, unknown>
  parent?: VueComponentInternalInstance | null
  vnode?: {
    props?: Record<string, unknown> | null
  } | null
}

interface EditorWithVueContext extends Editor {
  contentComponent?: VueComponentInternalInstance | null
}

interface ElementWithVueContext extends HTMLElement {
  __vueParentComponent?: VueComponentInternalInstance | null
}

function isDefaultEditorInstance(instance: VueComponentInternalInstance): boolean {
  return (
    !!instance.props &&
    Object.prototype.hasOwnProperty.call(instance.props, 'cover') &&
    typeof getCoverUpdateHandler(instance) !== 'undefined'
  )
}

function getCoverUpdateHandler(
  instance: VueComponentInternalInstance
): CoverUpdateHandler | undefined {
  const handler = instance.vnode?.props?.['onUpdate:cover']
  if (typeof handler === 'function') {
    return handler as (value: string) => void
  }
  if (Array.isArray(handler)) {
    return handler as Array<(value: string) => void>
  }
  return undefined
}

function findInInstanceChain(
  start: VueComponentInternalInstance | null | undefined
): VueComponentInternalInstance | null {
  let instance = start
  while (instance) {
    if (isDefaultEditorInstance(instance)) {
      return instance
    }
    instance = instance.parent
  }
  return null
}

function findDefaultEditorInstance(editor: Editor): VueComponentInternalInstance | null {
  const direct = findInInstanceChain((editor as EditorWithVueContext).contentComponent)
  if (direct) {
    return direct
  }

  // Fallback for Vue dev builds or host versions that expose component metadata on DOM nodes.
  let element: ElementWithVueContext | null = editor.view.dom as ElementWithVueContext
  while (element) {
    const fromElement = findInInstanceChain(element.__vueParentComponent)
    if (fromElement) {
      return fromElement
    }
    element = element.parentElement as ElementWithVueContext | null
  }
  return null
}

/**
 * Reads the current cover value from Halo's DefaultEditor component.
 */
export function readEditorCover(editor: Editor): string {
  const instance = findDefaultEditorInstance(editor)
  const cover = instance?.props?.cover
  return typeof cover === 'string' ? cover : ''
}

/**
 * Updates the current post/page cover through Halo's v-model:cover handler.
 * This keeps the built-in cover preview and save state in sync with the sidebar.
 */
export function updateEditorCover(editor: Editor, cover: string): boolean {
  const instance = findDefaultEditorInstance(editor)
  if (!instance) {
    return false
  }
  const handler = getCoverUpdateHandler(instance)
  if (typeof handler === 'function') {
    handler(cover)
    return true
  }
  if (Array.isArray(handler) && handler.length > 0) {
    for (const callback of handler) {
      if (typeof callback === 'function') {
        callback(cover)
      }
    }
    return true
  }
  return false
}

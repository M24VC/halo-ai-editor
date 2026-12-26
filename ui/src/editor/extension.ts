import {
  Extension,
  TEXT_BUBBLE_MENU_KEY,
  ToolbarItem,
  type Editor,
  type ExtensionOptions,
  type NodeBubbleMenuType,
  type ToolbarItemType,
} from '@halo-dev/richtext-editor'
import { markRaw } from 'vue'
import { SparklesIcon } from '@/components/icons'
import { AiAssistantController } from './controller'

const controllers = new WeakMap<Editor, AiAssistantController>()

function getController(editor: Editor): AiAssistantController {
  let controller = controllers.get(editor)
  if (!controller) {
    controller = new AiAssistantController(editor)
    controllers.set(editor, controller)
  }
  return controller
}

/**
 * Adds an AI toolbar button, a selection bubble-menu action, and the mounted
 * assistant sidebar to Halo's default rich-text editor.
 */
export function createAiEditorExtension() {
  return Extension.create<ExtensionOptions>({
    name: 'haloAiEditorAssistant',

    onCreate() {
      getController(this.editor).mount()
    },

    onDestroy() {
      const controller = controllers.get(this.editor)
      if (controller) {
        controller.destroy()
        controllers.delete(this.editor)
      }
    },

    addOptions() {
      return {
        ...this.parent?.(),

        getToolbarItems({ editor }: { editor: Editor }): ToolbarItemType {
          const controller = getController(editor)
          return {
            priority: 900,
            component: markRaw(ToolbarItem),
            props: {
              editor,
              isActive: controller.state.open,
              icon: markRaw(SparklesIcon),
              title: 'AI 編輯助手',
              action: () => controller.toggle(),
            },
          }
        },

        getBubbleMenu({ editor }: { editor: Editor }): NodeBubbleMenuType {
          const controller = getController(editor)
          return {
            extendsKey: TEXT_BUBBLE_MENU_KEY,
            shouldShow: ({ state }) => !state.selection.empty,
            items: [
              {
                priority: 5,
                key: 'halo-ai-editor:ask-ai',
                props: {
                  icon: markRaw(SparklesIcon),
                  title: '問 AI 關於這段內容',
                  isActive: () => false,
                  action: () => {
                    controller.openFromSelection()
                  },
                },
              },
            ],
          }
        },
      }
    },
  })
}

import { definePlugin } from '@halo-dev/ui-shared'
import { createAiEditorExtension } from './editor/extension'

export default definePlugin({
  components: {},
  extensionPoints: {
    'default:editor:extension:create': () => [createAiEditorExtension()],
  },
})

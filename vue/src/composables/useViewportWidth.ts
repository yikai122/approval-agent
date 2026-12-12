import { onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * 视口宽度（响应式）。用于在窄窗口下隐藏次要表格列，避免固定操作列遮挡内容。
 */
export function useViewportWidth() {
  const width = ref(typeof window === 'undefined' ? 1440 : window.innerWidth)

  function update() {
    width.value = window.innerWidth
  }

  onMounted(() => {
    update()
    window.addEventListener('resize', update)
  })

  onBeforeUnmount(() => {
    window.removeEventListener('resize', update)
  })

  return width
}

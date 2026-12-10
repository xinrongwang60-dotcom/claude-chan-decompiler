/**
 * useRipple.ts —— 按钮点击涟漪（v3.19.2）
 *
 * 纯装饰：在点击位置插一个扩散圆点，620ms 后自动移除。
 * 不拦截事件、不改动原动作，调用方先 rippleAt(e) 再跑自己的逻辑即可。
 * 键盘触发（clientX/Y 为 0）时从按钮中心扩散，避免从左上角冒出来。
 */
export function rippleAt(e: MouseEvent): void {
  const host = e.currentTarget as HTMLElement | null
  if (!host || host.hasAttribute('disabled')) return

  const rect = host.getBoundingClientRect()
  const size = Math.max(rect.width, rect.height) * 2
  const cx = e.clientX || rect.left + rect.width / 2
  const cy = e.clientY || rect.top + rect.height / 2

  const dot = document.createElement('span')
  dot.className = 'cc-ripple'
  dot.style.width = size + 'px'
  dot.style.height = size + 'px'
  dot.style.left = cx - rect.left - size / 2 + 'px'
  dot.style.top = cy - rect.top - size / 2 + 'px'
  host.appendChild(dot)
  window.setTimeout(() => dot.remove(), 620)
}

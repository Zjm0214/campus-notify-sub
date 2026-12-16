// 访问令牌：URL 一次性注入的 token 只保存在内存中，不写入 localStorage / 浏览器历史
let memoryToken = ''

export function getToken() {
  return memoryToken || localStorage.getItem('token') || ''
}

/** 消费通过 URL query 传入的 token（嵌入端兼容入口），仅驻留内存 */
export function consumeUrlToken(token) {
  memoryToken = token ? String(token) : ''
}

export function clearTokens() {
  memoryToken = ''
  localStorage.removeItem('token')
  localStorage.removeItem('user')
  sessionStorage.removeItem('embed-mode')
}

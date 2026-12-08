/**
 * fileKind.ts —— 打开文件时的统一类型判定（v3.9.0）
 *
 * 后端 MediaTypes / OfficeText 是最终权威；这里只负责在打开前决定走哪条链路：
 *   office  -> /api/document/analyze  -> OfficeViewer
 *   media   -> /api/media/info + /api/media/file（Range） -> MediaViewer
 *   text    -> /api/document/read -> CodeEditor
 *   其他    -> 反编译工程
 */

export type ContentKind = 'office' | 'image' | 'audio' | 'video' | 'text' | 'other'

export const OFFICE_EXT_RE = /\.(doc|docx|docm|dot|dotx|dotm|xls|xlsx|xlsm|xltx|xltm|xlsb|ppt|pptx|pptm|pps|ppsx|ppsm|odt|ods|odp|odg|epub)$/i

export const MEDIA_EXT_RE = /\.(png|apng|jpe?g|gif|webp|bmp|ico|svg|avif|mp3|wav|wave|ogg|oga|m4a|aac|flac|opus|weba|mp4|m4v|webm|ogv|mov|mkv|avi|wmv|flv)$/i

export const TEXT_EXT_RE = /\.(txt|text|log|ini|conf|cfg|properties|ya?ml|json|jsonc|xml|html?|xhtml|css|less|scss|sass|js|jsx|mjs|cjs|ts|tsx|vue|java|kt|kts|scala|groovy|py|pyw|rb|php|pl|pm|lua|go|rs|swift|c|h|cpp|hpp|cc|cxx|cs|vb|sql|sh|bash|zsh|bat|cmd|ps1|psm1|gradle|mf|mk|make|gitignore|gitattributes|editorconfig|md|markdown|rst|tex|csv|tsv|asm|v|vhdl|proto|tcl|lisp|clj|d|idl|toml|env|diff|patch|srt)$/i

/** 无扩展名但应按文本打开的文件名。 */
const TEXT_NAMES_RE = /^(makefile|dockerfile|hosts|htaccess)$/i

export function baseName(path: string): string {
  return String(path || '').split(/[\\/]/).pop() || ''
}

export function kindOfPath(path: string): ContentKind {
  const name = baseName(path)
  if (OFFICE_EXT_RE.test(name)) return 'office'
  if (MEDIA_EXT_RE.test(name)) {
    if (/\.(png|apng|jpe?g|gif|webp|bmp|ico|svg|avif)$/i.test(name)) return 'image'
    if (/\.(mp3|wav|wave|ogg|oga|m4a|aac|flac|opus|weba)$/i.test(name)) return 'audio'
    return 'video'
  }
  if (TEXT_EXT_RE.test(name) || TEXT_NAMES_RE.test(name)) return 'text'
  return 'other'
}

/** 与后端 MediaTypes.mimeOf 保持一致；仅用于前端展示，真正响应头由后端给。 */
export function mimeOfPath(path: string): string {
  const name = baseName(path).toLowerCase()
  const ext = name.includes('.') ? name.slice(name.lastIndexOf('.') + 1) : ''
  const map: Record<string, string> = {
    png: 'image/png', apng: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg',
    gif: 'image/gif', webp: 'image/webp', bmp: 'image/bmp', ico: 'image/x-icon',
    svg: 'image/svg+xml', avif: 'image/avif',
    mp3: 'audio/mpeg', wav: 'audio/wav', wave: 'audio/wav', ogg: 'audio/ogg',
    oga: 'audio/ogg', opus: 'audio/ogg', m4a: 'audio/mp4', aac: 'audio/aac',
    flac: 'audio/flac', weba: 'audio/webm',
    mp4: 'video/mp4', m4v: 'video/mp4', webm: 'video/webm', ogv: 'video/ogg',
    mov: 'video/quicktime', mkv: 'video/x-matroska', avi: 'video/x-msvideo',
    wmv: 'video/x-ms-wmv', flv: 'video/x-flv',
  }
  return map[ext] || 'application/octet-stream'
}

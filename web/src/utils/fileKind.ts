/**
 * fileKind.ts —— 打开文件时的统一类型判定（v3.9.0）
 *
 * 后端 MediaTypes / OfficeText 是最终权威；这里只负责在打开前决定走哪条链路：
 *   office  -> /api/document/analyze  -> OfficeViewer
 *   media   -> /api/media/info + /api/media/file（Range） -> MediaViewer
 *   text    -> /api/document/read -> CodeEditor
 *   其他    -> 反编译工程
 */

export type ContentKind = 'office' | 'image' | 'audio' | 'video' | 'pdf' | 'text' | 'archive' | 'binary' | 'other'

/** v3.13.0：原生二进制（无文本可读性），走十六进制查看器而非编辑器。 */
export const BINARY_EXT_RE = /\.(dll|exe|so|dylib|bin|o|obj|a|lib|pdb|sys|drv|efi|o2|elf|node|wasm|pak|dat|db|sqlite3?|class\.bin)$/i

/** v3.10.0：7z/rar 无内置解压库，明确排除，避免"打进去打不开"。 */
export const ARCHIVE_EXT_RE = /\.(zip|jar|war|ear|apk|aar|vsix|jmod|tar|tgz|gz)$/i

export const OFFICE_EXT_RE = /\.(doc|docx|docm|dot|dotx|dotm|xls|xlsx|xlsm|xltx|xltm|xlsb|ppt|pptx|pptm|pps|ppsx|ppsm|odt|ods|odp|odg|epub)$/i

export const MEDIA_EXT_RE = /\.(png|apng|jpe?g|gif|webp|bmp|ico|svg|avif|mp3|wav|wave|ogg|oga|m4a|aac|flac|opus|weba|mp4|m4v|webm|ogv|mov|mkv|avi|wmv|flv)$/i

export const TEXT_EXT_RE = /\.(txt|text|log|ini|conf|cfg|properties|ya?ml|toml|env|editorconfig|npmrc|gitmodules|babelrc|eslintrc|prettierrc|gitignore|gitattributes|dockerignore|json|jsonc|json5|xml|xsl|xsd|dtd|wsdl|tld|tag|fxml|mxml|pom|svg|html?|xhtml|jsp|vue|svelte|hbs|handlebars|css|less|scss|sass|js|jsx|mjs|cjs|mts|cts|ts|tsx|java|kt|kts|scala|groovy|gradle|py|pyw|pyi|ipynb|rb|rake|php|phtml|pl|pm|lua|r|rmd|go|rs|swift|c|h|cpp|hpp|cc|cxx|cs|vb|vbs|sql|mysql|pgsql|sh|bash|zsh|fish|bat|cmd|ps1|psm1|awk|sed|mf|mk|make|dockerfile|cmake|md|markdown|mdx|rst|tex|csv|tsv|asm|s|v|sv|vhdl|proto|thrift|tcl|lisp|clj|cljs|cljc|edn|d|idl|diff|patch|srt|tf|tfvars|hcl|graphql|gql|ex|exs|erl|hrl|hs|lhs|fs|fsx|fsproj|jl|sol|coffee|ftl|vm|liquid|pug|twig|nix|m|mm|f|f90|for|sty|el|scm|as|nsi|bbcode|pas|dpr|dfm|zig|nim)$/i

/** 无扩展名但应按文本打开的文件名。 */
const TEXT_NAMES_RE = /^(makefile|gnumakefile|dockerfile|hosts|htaccess|cmakelists)$/i

export function baseName(path: string): string {
  return String(path || '').split(/[\\/]/).pop() || ''
}

export function kindOfPath(path: string): ContentKind {
  const name = baseName(path)
  if (OFFICE_EXT_RE.test(name)) return 'office'
  if (/\.pdf$/i.test(name)) return 'pdf'
  if (ARCHIVE_EXT_RE.test(name)) return 'archive'
  if (MEDIA_EXT_RE.test(name)) {
    if (/\.(png|apng|jpe?g|gif|webp|bmp|ico|svg|avif)$/i.test(name)) return 'image'
    if (/\.(mp3|wav|wave|ogg|oga|m4a|aac|flac|opus|weba)$/i.test(name)) return 'audio'
    return 'video'
  }
  if (TEXT_EXT_RE.test(name) || TEXT_NAMES_RE.test(name)) return 'text'
  // v3.13.0：原生二进制优先走 hex 查看，别再读成空白文本
  if (BINARY_EXT_RE.test(name)) return 'binary'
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
    pdf: 'application/pdf',
  }
  return map[ext] || 'application/octet-stream'
}

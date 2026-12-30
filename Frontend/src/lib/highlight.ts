const JAVA_KEYWORDS = new Set([
  'abstract', 'assert', 'boolean', 'break', 'byte', 'case', 'catch', 'class', 'const', 'continue',
  'default', 'do', 'double', 'else', 'enum', 'extends', 'final', 'finally', 'float', 'for', 'if',
  'implements', 'import', 'instanceof', 'int', 'interface', 'long', 'native', 'new', 'package',
  'private', 'protected', 'public', 'return', 'short', 'static', 'strictfp', 'super', 'switch',
  'synchronized', 'this', 'throw', 'throws', 'transient', 'try', 'void', 'volatile', 'while',
  'record', 'var', 'yield', 'sealed', 'permits', 'true', 'false', 'null',
])

export type HighlightToken = { kind: 'kw' | 'str' | 'cmt' | 'num' | 'ann' | 'plain'; text: string }

export function languageForPath(path?: string) {
  if (!path) return 'plain'
  if (/\.(java|kt)$/i.test(path)) return 'java'
  if (/\.(xml|html)$/i.test(path)) return 'markup'
  if (/\.(ya?ml)$/i.test(path)) return 'yaml'
  if (/\.(properties|gradle)$/i.test(path)) return 'props'
  return 'plain'
}

export function tokenizeLine(line: string, language: string): HighlightToken[] {
  if (language === 'plain' || !line) return [{ kind: 'plain', text: line || ' ' }]
  const tokens: HighlightToken[] = []
  let remaining = line
  const push = (kind: HighlightToken['kind'], text: string) => {
    if (!text) return
    const last = tokens.at(-1)
    if (last && last.kind === kind) last.text += text
    else tokens.push({ kind, text })
  }
  while (remaining.length) {
    if (language === 'java' && remaining.startsWith('//')) {
      push('cmt', remaining)
      break
    }
    if (remaining.startsWith('/*') || remaining.startsWith('*') && tokens.length === 0) {
      const end = remaining.indexOf('*/')
      if (remaining.startsWith('/*') && end >= 0) {
        push('cmt', remaining.slice(0, end + 2))
        remaining = remaining.slice(end + 2)
        continue
      }
      if (remaining.trimStart().startsWith('*')) {
        push('cmt', remaining)
        break
      }
    }
    const stringMatch = remaining.match(/^("([^"\\]|\\.)*"|'([^'\\]|\\.)*')/)
    if (stringMatch) {
      push('str', stringMatch[0])
      remaining = remaining.slice(stringMatch[0].length)
      continue
    }
    if (language === 'java' && remaining.startsWith('@')) {
      const ann = remaining.match(/^@[A-Za-z_][\w.]*/)?.[0] ?? '@'
      push('ann', ann)
      remaining = remaining.slice(ann.length)
      continue
    }
    const ident = remaining.match(/^[A-Za-z_][\w]*/)?.[0]
    if (ident) {
      push(language === 'java' && JAVA_KEYWORDS.has(ident) ? 'kw' : 'plain', ident)
      remaining = remaining.slice(ident.length)
      continue
    }
    const num = remaining.match(/^\d[\d._]*/)?.[0]
    if (num) {
      push('num', num)
      remaining = remaining.slice(num.length)
      continue
    }
    push('plain', remaining[0])
    remaining = remaining.slice(1)
  }
  return tokens.length ? tokens : [{ kind: 'plain', text: ' ' }]
}

export function parseLineRange(lineRange?: string): { start?: number; end?: number } {
  if (!lineRange) return {}
  const match = lineRange.match(/(\d+)(?:\s*[-–:]\s*(\d+))?/)
  if (!match) return {}
  const start = Number(match[1])
  const end = match[2] ? Number(match[2]) : start
  return { start, end }
}

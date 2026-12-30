import { useEffect, useRef, useState } from 'react'
import { repositoryFileApi } from '../../lib/api'
import { languageForPath, tokenizeLine } from '../../lib/highlight'
import type { RepositoryDirectoryListing, RepositoryFileInfo } from '../../lib/types'

function parentDir(path: string) {
  const index = path.replace(/\/$/, '').lastIndexOf('/')
  return index < 0 ? '' : path.slice(0, index)
}

function formatSize(size: number) {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / (1024 * 1024)).toFixed(1)} MB`
}

/**
 * Read-only source browser for the connected repository's checked-out
 * workspace (`GET /api/v1/repositories/{id}/files`). Every entry comes from
 * the backend — no file is invented, and a file that cannot be read reports
 * the backend's reason. Displayed content has secrets redacted by the same
 * sanitizer the investigation agent sees.
 */
export function SourceViewer({ repositoryId, initialPath, highlightStart, highlightEnd, embedded }: {
  repositoryId?: number
  initialPath?: string
  highlightStart?: number
  highlightEnd?: number
  embedded?: boolean
}) {
  const [directory, setDirectory] = useState(() => parentDir(initialPath ?? ''))
  const [listing, setListing] = useState<RepositoryDirectoryListing>()
  const [listingError, setListingError] = useState<string>()
  const [loadingListing, setLoadingListing] = useState(true)
  const [selectedFile, setSelectedFile] = useState<string | undefined>(initialPath)
  const [pendingFile, setPendingFile] = useState<string | undefined>(initialPath)
  const [content, setContent] = useState<string>()
  const [contentError, setContentError] = useState<string>()
  const [loadingContent, setLoadingContent] = useState(() => Boolean(initialPath))
  const token = localStorage.getItem('jark.accessToken')
  const highlightRef = useRef<HTMLDivElement>(null)

  // Adjust state during render when a new file is requested from elsewhere
  // (e.g. "View source" on a finding): the viewer opens that file instead of
  // the one it was showing. Loading is set by the navigation handlers, and
  // the fetch effect below only settles state in promise callbacks.
  const [prevInitialPath, setPrevInitialPath] = useState(initialPath)
  if (prevInitialPath !== initialPath) {
    setPrevInitialPath(initialPath)
    if (initialPath) {
      setSelectedFile(initialPath)
      setPendingFile(initialPath)
      setDirectory(parentDir(initialPath))
      setLoadingListing(true)
      setLoadingContent(true)
    }
  }

  const goToDirectory = (path: string) => {
    setDirectory(path)
    setLoadingListing(true)
  }

  useEffect(() => {
    if (!repositoryId || !token) return
    let active = true
    void repositoryFileApi.list(repositoryId, directory, token)
      .then((result) => { if (active) { setListing(result); setListingError(undefined) } })
      .catch((reason: unknown) => { if (active) { setListing(undefined); setListingError(reason instanceof Error ? reason.message : 'Unable to list repository files.') } })
      .finally(() => { if (active) setLoadingListing(false) })
    return () => { active = false }
  }, [directory, repositoryId, token])

  useEffect(() => {
    if (!pendingFile || !repositoryId || !token) return
    let active = true
    void repositoryFileApi.read(repositoryId, pendingFile, token)
      .then((result) => { if (active) { setContent(result.content ?? ''); setContentError(undefined) } })
      .catch((reason: unknown) => { if (active) { setContent(undefined); setContentError(reason instanceof Error ? reason.message : 'Unable to read this file.') } })
      .finally(() => { if (active) { setLoadingContent(false); setPendingFile(undefined) } })
    return () => { active = false }
  }, [pendingFile, repositoryId, token])

  const openFile = (file: RepositoryFileInfo) => {
    if (!repositoryId || !token) return
    setSelectedFile(file.relativePath)
    setPendingFile(file.relativePath)
    setContent(undefined)
    setContentError(undefined)
    setLoadingContent(true)
  }

  useEffect(() => {
    highlightRef.current?.scrollIntoView({ block: 'center', behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
  }, [content, highlightStart, selectedFile])

  const crumbs = directory ? directory.split('/') : []
  const directories = listing?.directories ?? []
  const files = listing?.files ?? []
  const lines = content?.split('\n') ?? []
  const language = languageForPath(selectedFile)
  const endLine = highlightEnd ?? highlightStart

  return <section className={embedded ? 'embedded-panel' : 'page'}>
    {!embedded && <div className="page-heading">
      <div>
        <p className="eyebrow">REPOSITORY SOURCE</p>
        <h1>Source viewer</h1>
        <p>Browse the checked-out workspace exactly as the investigation agent sees it. Secrets are redacted in displayed content.</p>
      </div>
    </div>}
    {!repositoryId ? <div className="empty-state"><h2>Connect a repository to browse its source.</h2></div>
      : !token ? <div className="empty-state"><h2>Sign in to browse repository source.</h2></div>
      : <>
        <div className="panel">
          <p className="mono">
            <button className="button secondary" onClick={() => goToDirectory('')}>workspace root</button>
            {crumbs.map((crumb, index) => (
              <span key={crumb}> / <button className="button secondary" onClick={() => goToDirectory(crumbs.slice(0, index + 1).join('/'))}>{crumb}</button></span>
            ))}
          </p>
          {listingError && <p className="notice" role="alert">Unable to list this directory: {listingError}</p>}
          {loadingListing ? <p className="muted" role="status">Loading directory…</p>
            : !listingError && directories.length === 0 && files.length === 0
              ? <p className="muted">This directory is empty.</p>
              : <div className="finding-list">
                {directories.map((dir) => (
                  <button key={dir} className="tree-item" onClick={() => goToDirectory(dir)}>
                    <span className="diff-status">D</span>{dir.split('/').pop() ?? dir}<small>directory</small>
                  </button>
                ))}
                {files.map((file) => (
                  <button key={file.relativePath} className={`tree-item ${file.relativePath === selectedFile ? 'selected' : ''}`} onClick={() => void openFile(file)}>
                    <span className="diff-status">F</span>{file.fileName}<small>{formatSize(file.size)}</small>
                  </button>
                ))}
              </div>}
        </div>
        <div className="panel">
          <h2>{selectedFile ?? 'No file selected'}</h2>
          {loadingContent ? <p className="muted" role="status">Loading file…</p>
            : contentError ? <p className="notice" role="alert">Unable to read this file: {contentError}</p>
            : content === undefined ? <p className="muted">Select a file above to read its contents from the workspace.</p>
            : lines.length === 0 ? <p className="muted">This file is empty.</p>
            : <div className="source-view" aria-label={`Source of ${selectedFile}`}>
              {lines.map((line, index) => {
                const lineNumber = index + 1
                const highlighted = Boolean(highlightStart && lineNumber >= highlightStart && lineNumber <= (endLine ?? highlightStart))
                return <div className={`source-line ${highlighted ? 'is-highlighted' : ''}`} key={index} ref={highlighted && lineNumber === highlightStart ? highlightRef : undefined}>
                  <span className="source-line-number">{lineNumber}</span>
                  <code>{tokenizeLine(line, language).map((token, tokenIndex) => (
                    <span className={`tok-${token.kind}`} key={tokenIndex}>{token.text}</span>
                  ))}</code>
                </div>
              })}
            </div>}
        </div>
      </>}
  </section>
}

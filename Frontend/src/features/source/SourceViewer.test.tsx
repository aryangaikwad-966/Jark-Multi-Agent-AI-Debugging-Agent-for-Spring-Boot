import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SourceViewer } from './SourceViewer'

function jsonResponse(payload: unknown) {
  return {
    ok: true,
    status: 200,
    text: async () => JSON.stringify(payload),
  }
}

describe('SourceViewer', () => {
  beforeEach(() => {
    localStorage.setItem('jark.accessToken', 'test-token')
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (url.includes('/files/content')) {
        return jsonResponse({
          success: true,
          data: { success: true, message: 'File read successfully', content: 'class Main {\n  void run() {}\n}', filePath: 'src/Main.java' },
        })
      }
      return jsonResponse({
        success: true,
        data: {
          success: true,
          message: 'Files listed successfully',
          files: [{ relativePath: 'src/Main.java', fileName: 'Main.java', size: 120, lastModified: '2026-12-29T00:00:00Z' }],
          directories: ['src'],
          directoryPath: '',
        },
      })
    }))
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    localStorage.clear()
  })

  it('lists real files from the backend and reads a selected file with line numbers', async () => {
    render(<SourceViewer repositoryId={1} />)
    expect(await screen.findByText('Main.java')).toBeInTheDocument()
    fireEvent.click(screen.getByText('Main.java'))
    await waitFor(() => expect(screen.getByLabelText('Source of src/Main.java').querySelector('code')?.textContent).toContain('class Main {'))
    expect(screen.getByText('1')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
  })

  it('shows the backend error instead of an empty listing when the workspace is unavailable', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: false, message: 'Repository workspace not available' })))
    render(<SourceViewer repositoryId={1} />)
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Repository workspace not available'))
  })
})

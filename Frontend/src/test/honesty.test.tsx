import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { App } from '../app/App'

describe('honest data surfaces', () => {
  afterEach(cleanup)
  beforeEach(() => { window.location.hash = '#landing' })

  it('offers the real GitHub and account entry points without demo data', () => {
    render(<App />)
    expect(screen.queryByRole('button', { name: 'Explore demo' })).not.toBeInTheDocument()
    expect(screen.queryByText(/DEMO DATA/)).not.toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'Connect GitHub' }).length).toBeGreaterThan(0)
    expect(screen.getAllByRole('button', { name: 'Sign in' }).length).toBeGreaterThan(0)
    expect(screen.getAllByRole('button', { name: 'Sign up' }).length).toBeGreaterThan(0)
  })

  it('routes a starter prompt through authentication before repository work', () => {
    render(<App />)
    fireEvent.click(screen.getByRole('button', { name: /Trace a runtime failure/ }))
    expect(window.location.hash).toBe('#connect')
    expect(screen.getByRole('heading', { name: 'Connect a GitHub repository' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Sign in to JARK' })).toBeInTheDocument()
  })

  it('shows a connect prompt instead of fabricated metrics on overview', () => {
    window.location.hash = '#overview'
    render(<App />)
    expect(screen.getAllByText('No repository connected').length).toBeGreaterThan(0)
    fireEvent.click(screen.getAllByRole('button', { name: 'Connect a repository' })[0])
    expect(window.location.hash).toBe('#connect')
  })

  it('keeps the theme action synchronized with the persisted theme', async () => {
    localStorage.setItem('jark.theme', 'light')
    render(<App />)
    await waitFor(() => expect(document.documentElement.dataset.theme).toBe('light'))
    expect(screen.getByRole('button', { name: 'Switch to dark theme' })).toBeInTheDocument()
  })
})

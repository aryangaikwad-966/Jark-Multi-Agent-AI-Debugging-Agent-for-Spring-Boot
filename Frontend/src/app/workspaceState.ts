import type { InspectorTab } from '../lib/types'

export interface InspectionState {
  tab: InspectorTab
  sourcePath?: string
  sourceLine?: number
  sourceEndLine?: number
}

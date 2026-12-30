export type Page =
  | 'landing'
  | 'login'
  | 'signup'
  | 'connect'
  | 'analysis'
  | 'overview'
  | 'investigate'
  | 'findings'
  | 'plans'
  | 'execution'
  | 'verification'
  | 'reports'
  | 'history'
  | 'settings'
  | 'source'

export type InspectorTab = 'repository' | 'evidence' | 'source' | 'remediation' | 'report'

export type AvatarState =
  | 'sleeping'
  | 'waking'
  | 'idle'
  | 'listening'
  | 'thinking'
  | 'searching'
  | 'working'
  | 'curious'
  | 'happy'
  | 'excited'
  | 'bored'
  | 'suspicious'
  | 'angry'
  | 'drowsy'
  | 'confused'
  | 'surprised'
  | 'proud'
  | 'shy'
  | 'sad'
  | 'laughing'
  | 'scared'
  | 'playful'
  | 'celebrate'

export type FindingSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW'

export interface Finding {
  id: string
  severity: FindingSeverity
  title: string
  description?: string
  location: string
  filePath?: string
  module: string
  evidence: string[]
  status: 'Evidence-backed' | 'Generated' | 'Investigated'
  validationStatus?: string
}

export interface RepositoryStatus {
  id: number
  name: string
  status: 'PENDING' | 'CLONING' | 'VALIDATING' | 'READY' | 'FAILED' | 'INDEX_FAILED'
  isJavaSpring: boolean
  detectedTechnologies: string[]
  errorMessage?: string
  lastUpdatedAt: string
}

export interface ApiEnvelope<T> {
  success: boolean
  message?: string
  data?: T
  errors?: Array<{ field?: string; message: string }>
}

export interface AgentTrace {
  id: number
  investigationId?: number
  stepType: string
  description: string
  observation?: string
  timestamp: string
}

export interface ApiFinding {
  id: number
  issueType: string
  severity: FindingSeverity | 'CRITICAL'
  title: string
  description: string
  filePath: string
  lineRange?: string
  validationStatus: string
  suggestedRemediation?: string
}

export interface EngineeringPlan {
  id: number
  findingId: number
  investigationId: number
  title: string
  description: string
  rootCause?: string
  affectedFiles?: string
  proposedChanges?: string
  risk?: string
  verificationStrategy?: string
  rollbackStrategy?: string
  scopeBoundaries?: string
  status: string
}

export interface Remediation {
  id: number
  planId: number
  strategy: string
  status: string
  diff?: string
  modifiedFiles?: string
  withinScope: boolean
  errorMessage?: string
  rollbackInfo?: string
  approvalId?: number
  approvalDecision?: string
  approvedAt?: string
  startedAt?: string
  completedAt?: string
}

export interface VerificationResult {
  id: number
  status: string
  intendedFilesModified: boolean
  unauthorizedFilesDetected: boolean
  diffMatchesPlan: boolean
  buildStatus?: string
  testStatus?: string
  staticAnalysisStatus?: string
  unexpectedModifications: boolean
  repairAttemptCount: number
  verificationLog?: string
}

export interface ExecutionEventPayload {
  remediation?: Remediation
  verification?: VerificationResult
  status?: string
  message?: string
}

export interface InvestigationSummary {
  id: number
  repositoryId: number
  title: string
  status: string
  startedAt: string
  completedAt?: string
}

export interface EngineeringReport {
  reportId: string
  investigationId: number
  repositoryName: string
  repositoryUrl?: string
  generatedAt: string
  overallStatus: string
  executiveSummary: string
  markdownReport: string
}

export interface HypothesisEvidenceView {
  id: number
  challengeRound: number
  evidenceType: string
  source?: string
  filePath?: string
  lineRange?: string
  content?: string
  createdAt: string
}

export interface HypothesisView {
  id: number
  hypothesisKey: string
  originModelId: string
  originModelName: string
  status: string
  confidence?: number
  diagnosis?: Record<string, unknown>
  proposals?: Array<Record<string, unknown>>
  evidence?: HypothesisEvidenceView[]
  createdAt: string
}

export interface ChallengeView {
  id: number
  hypothesisId?: number
  reviewerModelId: string
  reviewerModelName: string
  round: number
  verdict: string
  response?: Record<string, unknown>
  createdAt: string
}

export interface ModelExecutionView {
  id: number
  modelId: string
  provider: string
  modelName: string
  purpose: string
  success: boolean
  latencyMs?: number
  attempts: number
  error?: string
  createdAt: string
}

export interface InvestigationAnalysis {
  hypotheses: HypothesisView[]
  challenges: ChallengeView[]
  modelExecutions: ModelExecutionView[]
}

export interface ReproductionTestView {
  id: number
  investigationId?: number
  findingId?: number
  hypothesisId?: number
  phase: string
  testFilePath?: string
  testPackage?: string
  testClassName?: string
  expectedBehavior?: string
  testSource?: string
  outcome?: string
  failureAnalysis?: string
  exitCode?: number
  executedAt?: string
  createdAt: string
}

export interface RepositoryInfo {
  id: number
  userId: number
  name: string
  url: string
  branch: string
  status: string
  createdAt: string
  updatedAt: string
}

export interface EvidenceItem {
  id: number
  source?: string
  type?: string
  filePath?: string
  lineRange?: string
  className?: string
  methodName?: string
  annotationName?: string
  content?: string
  confidence?: number
}

export interface RemediationEvaluationMetrics {
  totalCases: number
  completedRemediations: number
  verifiedRemediations: number
  fixSuccessRate?: number | null
  verificationPassRate?: number | null
  regressionRate?: number | null
  repairAttempts: number
  repairSuccesses: number
  repairSuccessRate?: number | null
  rollbackRate?: number | null
  patchCorrectness?: number | null
  scopeCompliance?: number | null
}

export interface RemediationCaseResult {
  remediationId: number
  planId: number
  remediationStatus: string
  withinScope?: boolean
  completedAt?: string
  verificationStatus?: string
  repairAttemptCount?: number
  patchCorrect: boolean
  scopeCompliant: boolean
}

export interface RemediationEvaluationReport {
  generatedAt: string
  metrics: RemediationEvaluationMetrics
  cases: RemediationCaseResult[]
}

export interface RepositoryFileInfo {
  relativePath: string
  fileName: string
  size: number
  lastModified: string
}

export interface RepositoryDirectoryListing {
  success: boolean
  message: string
  files: RepositoryFileInfo[] | null
  directories: string[] | null
  directoryPath: string | null
}

export interface RepositoryFileContent {
  success: boolean
  message: string
  content: string | null
  filePath: string | null
}

export interface LlmModelView {
  id: string
  provider: string
  model: string
  roles: string[]
  timeoutMs: number
  available: boolean
}

export interface LlmBudgetsView {
  maxModelCalls: number
  maxChallengeRounds: number
  maxHypotheses: number
  maxConcurrentModels: number
}

export interface LlmConfigResponse {
  multiModelEnabled: boolean
  multiModelActive: boolean
  models: LlmModelView[]
  budgets: LlmBudgetsView
}

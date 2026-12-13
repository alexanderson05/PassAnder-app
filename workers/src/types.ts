export interface D1PreparedStatementCompat {
  bind(...values: unknown[]): D1PreparedStatementCompat;
  first<T = Record<string, unknown>>(colName?: string): Promise<T | null>;
  all<T = Record<string, unknown>>(): Promise<{ results: T[] }>;
  run(): Promise<{ success: boolean; meta?: { changes?: number } }>;
}

export interface D1DatabaseCompat {
  prepare(query: string): D1PreparedStatementCompat;
  batch<T = Record<string, unknown>>(
    statements: D1PreparedStatementCompat[]
  ): Promise<Array<{ success: boolean; meta?: { changes?: number }; results?: T[] }>>;
}

export interface WorkerEnv {
  DB: D1DatabaseCompat;
  ENVIRONMENT?: string;
  ACCESS_TOKEN_TTL_SECONDS?: string;
  REFRESH_TOKEN_TTL_SECONDS?: string;
  ALLOWED_ORIGINS?: string;
  JWT_SIGNING_SECRET?: string;
  TOTP_ENCRYPTION_KEY?: string;
  TURNSTILE_SECRET_KEY?: string;
  PERSONAL_ACCOUNT_EMAIL?: string;
  EMAIL_VERIFICATION_DISABLED?: string;
  BULK_DELETE_THRESHOLD?: string;
  BULK_DELETE_WINDOW_MS?: string;
  BULK_DELETE_COOLDOWN_MS?: string;
  FIREBASE_PROJECT_ID?: string;
  FIREBASE_CLIENT_EMAIL?: string;
  FIREBASE_PRIVATE_KEY?: string;
}

export interface AuthContext {
  userId: string;
  email: string;
  deviceId: string;
  sessionId: string;
}

export interface UserRow {
  id: string;
  email: string;
  email_verified: number;
  password_hash: string;
  password_salt: string;
  kdf_params_json: string;
  totp_secret_encrypted: string | null;
  totp_enabled: number;
  failed_login_attempts: number;
  locked_until: number | null;
  created_at: number;
  updated_at: number;
}

export interface DeviceRow {
  id: string;
  user_id: string;
  device_name: string;
  device_model: string;
  os_version: string;
  is_authorized: number;
  is_revoked: number;
  is_dismissed: number;
  remote_lock_required: number;
  last_sync_at: number | null;
  created_at: number;
  updated_at: number;
}

export interface SessionRow {
  id: string;
  user_id: string;
  device_id: string;
  refresh_token_hash: string;
  refresh_family_id: string;
  is_rotated: number;
  expires_at: number;
  revoked_at: number | null;
  created_at: number;
}

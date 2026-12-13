// Shared API Contracts between PassAnder Android Client and Cloudflare Workers Backend

export interface RegisterRequest {
  email: string;
  accountAuthVerifier: string; // Client-derived Argon2id verifier of Account Password (never Master Password)
  deviceId: string;
  deviceName: string;
  deviceModel: string;
  osVersion: string;
  turnstileToken?: string;
}

export interface RegisterResponse {
  userId: string;
  email: string;
  emailVerified: boolean;
  verificationDispatchStatus: string;
  devVerificationCode?: string; // Populated only in local/test non-production mode
}

export interface VerifyEmailRequest {
  email: string;
  token: string;
}

export interface LoginRequest {
  email: string;
  accountAuthVerifier: string;
  deviceId: string;
  deviceName: string;
  deviceModel: string;
  osVersion: string;
  totpCode?: string;
  turnstileToken?: string;
}

export interface AuthSessionResponse {
  userId: string;
  email: string;
  emailVerified: boolean;
  totpEnabled: boolean;
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  isNewDevice: boolean;
  newDeviceAlertMessage?: string;
}

export interface RefreshRequest {
  refreshToken: string;
  deviceId: string;
}

export interface VaultKeyBundleDto {
  vaultId: string;
  wrappedKeyBundleJson: string;
  keyVersion: number;
  updatedAt: number;
}

export interface SyncRecordChangeDto {
  id: string;
  baseVersion: number;
  cryptoVersion?: number;
  encryptedPayloadJson: string;
  deleted: boolean;
  updatedAt: number;
}

export interface SyncRequest {
  sinceTimestamp: number;
  changes: SyncRecordChangeDto[];
}

export interface RemoteVaultRecordDto {
  id: string;
  version: number;
  cryptoVersion?: number;
  encryptedPayloadJson: string;
  deleted: boolean;
  updatedAt: number;
  updatedByDeviceId: string;
}

export interface SyncAppliedRecordDto {
  id: string;
  version: number;
  cryptoVersion: number;
}

export interface SyncConflictDto {
  id: string;
  clientBaseVersion: number;
  serverRecord: RemoteVaultRecordDto;
}

export interface SyncResponse {
  serverTimestamp: number;
  appliedIds: string[];
  appliedRecords?: SyncAppliedRecordDto[];
  conflicts: SyncConflictDto[];
  remoteChanges: RemoteVaultRecordDto[];
  remoteLockRequired: boolean;
}

export interface DeviceDto {
  id: string;
  deviceName: string;
  deviceModel: string;
  osVersion: string;
  isAuthorized: boolean;
  isRevoked: boolean;
  remoteLockRequired: boolean;
  lastSyncAt: number | null;
  createdAt: number;
}

export interface EmergencyLockRequest {
  revokeOtherDevices: boolean;
  targetDeviceIds?: string[];
  reason?: string;
}

export interface PairingInitiateRequest {
  targetDeviceId: string;
  targetDeviceName: string;
  ephemeralPublicKey: string;
  pairingNonce: string;
}

export interface PairingCompleteRequest {
  pairingId: string;
  encryptedKeyBundleJson: string;
}

export interface SupportTicketRequest {
  subject: string;
  category: string;
  description: string;
}

export interface ApiErrorResponse {
  error: string;
  code: string;
}

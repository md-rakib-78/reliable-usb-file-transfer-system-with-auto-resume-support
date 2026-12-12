CREATE TABLE IF NOT EXISTS transfers (
  id TEXT PRIMARY KEY,
  source TEXT NOT NULL,
  destination TEXT NOT NULL,
  staging TEXT NOT NULL,
  file_size INTEGER NOT NULL,
  source_mtime INTEGER NOT NULL,
  chunk_size INTEGER NOT NULL,
  threads INTEGER NOT NULL,
  max_retries INTEGER NOT NULL,
  overwrite INTEGER NOT NULL,
  storage_type TEXT NOT NULL,
  file_hash TEXT,
  status TEXT NOT NULL,
  failure_type TEXT NOT NULL DEFAULT 'NONE',
  message TEXT,
  transfer_ns INTEGER NOT NULL DEFAULT 0,
  recovery_ns INTEGER NOT NULL DEFAULT 0,
  retransmitted_bytes INTEGER NOT NULL DEFAULT 0,
  integrity TEXT NOT NULL DEFAULT 'NOT VERIFIED',
  created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS chunks (
  transfer_id TEXT NOT NULL REFERENCES transfers(id) ON DELETE CASCADE,
  chunk_index INTEGER NOT NULL,
  chunk_id TEXT NOT NULL UNIQUE,
  byte_offset INTEGER NOT NULL,
  length INTEGER NOT NULL,
  expected_hash TEXT NOT NULL,
  actual_hash TEXT,
  status TEXT NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  failures INTEGER NOT NULL DEFAULT 0,
  last_error TEXT,
  PRIMARY KEY (transfer_id, chunk_index)
);
CREATE TABLE IF NOT EXISTS pending_metadata (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,
  transfer_id TEXT NOT NULL,
  chunk_index INTEGER NOT NULL,
  status TEXT NOT NULL,
  actual_hash TEXT,
  attempts INTEGER NOT NULL,
  failures INTEGER NOT NULL,
  last_error TEXT,
  retransmitted INTEGER NOT NULL DEFAULT 0,
  FOREIGN KEY (transfer_id, chunk_index) REFERENCES chunks(transfer_id, chunk_index) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_chunks_status ON chunks(transfer_id, status);
CREATE INDEX IF NOT EXISTS idx_pending_transfer ON pending_metadata(transfer_id, seq);
CREATE INDEX IF NOT EXISTS idx_transfers_status ON transfers(status);

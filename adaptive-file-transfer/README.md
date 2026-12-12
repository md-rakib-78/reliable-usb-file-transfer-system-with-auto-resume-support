# Adaptive Parallel File Transfer System

Parallel local file transfer with SHA-256 integrity verification, SQLite metadata persistence and
adaptive selective chunk recovery.

## Run on Windows

1. Install a **JDK 21** (for example Eclipse Temurin) and **Apache Maven 3.9+**. Set `JAVA_HOME` to the JDK folder
   and add Maven's `bin` folder to `Path`.
2. Check in a new terminal: `java -version` and `mvn -version` (both must report Java 21 or newer).
3. Extract the ZIP, then in VS Code choose **File > Open Folder** and select `adaptive-file-transfer`.
   Install the recommended *Extension Pack for Java*.
4. In the VS Code terminal:

```powershell
mvn clean compile
mvn javafx:run
```

The first build needs internet access to download dependencies. You can also run `Main.java` with VS Code's Run button.

## Architecture mapping

| Diagram element | Classes |
|---|---|
| 1. Initialization and configuration | `FileMetadataExtractor`, `StorageDeviceDetector`, `DynamicChunkSizeSelector`, `ThreadNumberSelector` |
| 2. Chunking and SHA-256 | `FileChunker`, `SHA256Generator` |
| Parallel data transfer | `TransferCoordinator`, `ParallelThreadPool`, `ChunkDispatcher`, `ChunkTransferWorker` |
| 3. Chunk verification | `SHA256Verifier`, `ChunkValidator` |
| "Valid?" decision | `ChunkDispatcher.run` |
| 4. Metadata management | `PersistentMetadataQueue`, `MetadataSynchronizer`, `SQLiteMetadataRepository` |
| "All chunks completed?" decision | `TransferCoordinator.run` |
| 5. Adaptive recovery engine | `AdaptiveRecoveryEngine`, `RuntimeContextReader`, `PendingMetadataReplayer`, `RecoveryTaskGenerator`, `ParallelRecoveryScheduler` |
| Selective retransmission | `SelectiveChunkRetransmitter`, `ChunkDispatcher` |
| Reconstruction and final verification | `FileReconstructor`, `FinalSHA256Verifier` |
| Performance evaluation | `PerformanceEvaluator`, `CsvExporter` |

Layers: `ui` -> `application` -> core packages -> `infrastructure`. Nothing outside `ui` (and `Main`) imports JavaFX.
A replacement GUI only needs `ApplicationContext`, `TransferService`, `RecoveryService` and `TransferMonitor`.

## Design decisions to state in the thesis

- **Reconstruction.** Chunks are written with positional writes at their stored offsets into `<name>.<id>.part`.
  Reconstruction checks that verified chunks cover the file contiguously, fixes the length, verifies the full SHA-256,
  and only then renames the file to its final name. No second copy of the data is made.
- **Verification** reads each chunk back after `FileChannel.force`. The operating system may serve this read from its
  page cache, so it does not by itself prove what is on the physical medium.
- **Retries.** A chunk may fail `retries + 1` times. A missing device or changed source consumes no retry.
  Manual recovery gives each chunk a fresh retry budget.
- **Adaptation.** Chunk size and threads depend on file size, device type, CPU and memory. After I/O or device
  failures, recovery halves the worker count and repairs invalid chunks first.
- **Metrics.** Transfer time is active time from hashing to final verification (pauses excluded, sessions summed;
  after a crash, time since the last saved update is lost). Recovery time covers context reading, replay,
  reconciliation and retransmission. Overhead = recovery time / transfer time. Throughput = file size / transfer time.

## Manual testing ideas

- **Corrupted chunk:** pause a large transfer, change bytes inside an already verified region of the `.part` file
  with a hex editor, then resume. The final hash fails and only the damaged chunk is sent again.
- **Restart:** close or kill the application during a transfer, reopen it, open *History and recovery*, select the
  transfer and choose *Recover*.
- **Device removal:** unplug a USB destination during a transfer. The engine waits, then stops with a resumable
  failure. Reconnect it under the same drive letter and recover.
- **Source change:** edit the source while paused. The transfer stops with `SOURCE_CHANGED`.

## Data and configuration

Database, logs and optional overrides are in `%USERPROFILE%\.adaptive-transfer\`. Defaults are in
`src/main/resources/config/transfer.properties`. Only one application instance can run at a time.

## Limitations

- One file per transfer and one transfer at a time.
- Cancelled or failed transfers keep their `.part` file for recovery; delete it yourself if you do not need it.
- Storage detection on Windows uses PowerShell and may report `UNKNOWN`; select the device type manually then.
  macOS detection is not implemented.
- File permissions and timestamps are not copied.
- No automated tests are included.

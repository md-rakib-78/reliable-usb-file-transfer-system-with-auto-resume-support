package com.thesis.transfer.application;

import com.thesis.transfer.chunking.FileChunker;
import com.thesis.transfer.chunking.SHA256Generator;
import com.thesis.transfer.infrastructure.*;
import com.thesis.transfer.initialization.*;
import com.thesis.transfer.metadata.*;
import com.thesis.transfer.performance.CsvExporter;
import com.thesis.transfer.performance.PerformanceEvaluator;
import com.thesis.transfer.reconstruction.FileReconstructor;
import com.thesis.transfer.reconstruction.FinalSHA256Verifier;
import com.thesis.transfer.recovery.*;
import com.thesis.transfer.transfer.ChunkDispatcher;
import com.thesis.transfer.transfer.TransferCoordinator;
import com.thesis.transfer.verification.ChunkValidator;
import com.thesis.transfer.verification.SHA256Verifier;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;

/** Composition root. Any front end creates one of these and uses its two services. */
public class ApplicationContext implements AutoCloseable {

    private final FileChannel lockChannel;
    private final Database database;
    private final ConfigurationService configuration;
    private final TransferService transferService;
    private final RecoveryService recoveryService;

    public ApplicationContext() throws IOException, SQLException {
        AppPaths paths = AppPaths.createDefault();
        lockChannel = FileChannel.open(paths.lockFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock = lockChannel.tryLock();
        if (lock == null) {
            lockChannel.close();
            throw new IOException("The application is already running");
        }
        configuration = new ConfigurationService(paths.userConfig());
        database = new Database(paths.database());

        MetadataRepository repository = new SQLiteMetadataRepository(database);
        PersistentMetadataQueue queue = new PersistentMetadataQueue(repository);
        MetadataSynchronizer synchronizer = new MetadataSynchronizer(queue, repository);
        SHA256Generator generator = new SHA256Generator(configuration.ioBuffer());
        SHA256Verifier verifier = new SHA256Verifier();
        ChunkValidator validator = new ChunkValidator(generator, verifier);
        SelectiveChunkRetransmitter retransmitter = new SelectiveChunkRetransmitter();
        ChunkDispatcher dispatcher = new ChunkDispatcher(validator, retransmitter, configuration.ioBuffer());
        FileReconstructor reconstructor = new FileReconstructor();
        AdaptiveRecoveryEngine engine = new AdaptiveRecoveryEngine(
                new RuntimeContextReader(repository, queue), new PendingMetadataReplayer(synchronizer),
                new RecoveryTaskGenerator(validator), new ParallelRecoveryScheduler(dispatcher),
                retransmitter, reconstructor, configuration);
        PerformanceEvaluator evaluator = new PerformanceEvaluator();
        TransferCoordinator coordinator = new TransferCoordinator(repository, synchronizer, new FileChunker(),
                generator, dispatcher, engine, reconstructor, new FinalSHA256Verifier(generator, verifier), evaluator);

        transferService = new TransferService(repository, coordinator, new FileMetadataExtractor(),
                new StorageDeviceDetector(), new DynamicChunkSizeSelector(configuration),
                new ThreadNumberSelector(configuration), new CsvExporter(evaluator));
        recoveryService = new RecoveryService(repository, transferService);
        recoveryService.detectInterrupted();
    }

    public ConfigurationService configuration() { return configuration; }
    public TransferService transfers() { return transferService; }
    public RecoveryService recovery() { return recoveryService; }

    @Override
    public void close() throws SQLException, IOException {
        transferService.close();
        database.close();
        lockChannel.close();
    }
}

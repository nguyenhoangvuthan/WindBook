package dev.kent.windbook.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.kent.windbook.core.data.BookSourcesRepository
import dev.kent.windbook.core.data.DisplayPreferencesRepository
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.LibraryRepository
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.data.folders.FolderGrants
import dev.kent.windbook.core.data.folders.FolderRepository
import dev.kent.windbook.core.data.folders.FolderScanCoordinator
import dev.kent.windbook.core.data.folders.FolderScanner
import dev.kent.windbook.core.data.folders.DocumentsTreeAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import dev.kent.windbook.core.data.importer.BookImporter
import dev.kent.windbook.core.data.libraryDataStore
import dev.kent.windbook.input.KeyEventDispatcher
import dev.kent.windbook.library.ContentResolverImportSourceFactory
import dev.kent.windbook.library.ImportSourceFactory
import dev.kent.windbook.reader.source.SourceAccess
import dev.kent.windbook.reader.source.SourceMetadata
import dev.kent.windbook.reader.source.ReadiumSourceMetadata
import dev.kent.windbook.reader.BookOpener
import dev.kent.windbook.reader.ReaderEngine
import dev.kent.windbook.reader.ReadiumMetadataExtractor
import dev.kent.windbook.reader.ReadiumServices
import dev.kent.windbook.settings.AppCompatLocaleController
import dev.kent.windbook.settings.AppInfo
import dev.kent.windbook.settings.AppLocaleController
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): WindBookDatabase = WindBookDatabase.create(context)

    @Provides @Singleton
    fun fileStore(@ApplicationContext context: Context): BookFileStore = BookFileStore(context.filesDir)

    @Provides @Singleton
    fun readium(@ApplicationContext context: Context): ReadiumServices = ReadiumServices(context)

    @Provides @Singleton
    fun bookOpener(readium: ReadiumServices): BookOpener = ReaderEngine(readium, adapters = listOf(dev.kent.windbook.reader.formats.TxtAdapter(readium)))

    @Provides @Singleton
    fun sourceAccess(readium: ReadiumServices): SourceAccess = readium.sourceAccess

    @Provides @Singleton
    fun sourceMetadata(readium: ReadiumServices): SourceMetadata = ReadiumSourceMetadata(readium)

    @Provides @Singleton
    fun importer(db: WindBookDatabase, files: BookFileStore, readium: ReadiumServices): BookImporter =
        BookImporter(db.libraryDao(), files, ReadiumMetadataExtractor(readium), contents = dev.kent.windbook.core.data.PdfContentsRepository(db))

    @Provides @Singleton
    fun navigationAccess(): dev.kent.windbook.reader.ReaderNavigationAccess = dev.kent.windbook.reader.DefaultReaderNavigationAccess

    @Provides @Singleton
    fun bookmarks(db: WindBookDatabase) = dev.kent.windbook.core.data.BookmarkRepository(db)

    @Provides @Singleton
    fun pdfContents(db: WindBookDatabase) = dev.kent.windbook.core.data.PdfContentsRepository(db)

    @Provides @Singleton
    fun pdfContentsExtractor(readium: ReadiumServices) = dev.kent.windbook.reader.metadata.PdfContentsExtractor(readium)

    @Provides @Singleton
    fun bookTypography(db: WindBookDatabase) = dev.kent.windbook.core.data.BookTypographyRepository(db.bookPreferencesDao())

    @Provides @Singleton
    fun readerPreferences(@ApplicationContext context: Context) = dev.kent.windbook.core.data.ReaderPreferencesRepository(context.libraryDataStore)

    @Provides @Singleton
    fun libraryRepository(db: WindBookDatabase, files: BookFileStore): LibraryRepository =
        LibraryRepository(db.libraryDao(), files)

    @Provides @Singleton
    fun folderGrants(@ApplicationContext context: Context): FolderGrants = FolderGrants(context.contentResolver)

    @Provides @Singleton
    fun folders(db: WindBookDatabase, grants: FolderGrants): FolderRepository =
        FolderRepository(db, grants::persistedReadTrees, grants::releaseRead, grants::persistRead)

    @Provides @Singleton
    fun folderObservations(inputs: dev.kent.windbook.folders.RepositoryFolderObservations):
        dev.kent.windbook.folders.FolderObservations = inputs

    @Provides @Singleton
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides @Singleton
    fun folderCoverLoader(books: BookSourcesRepository, access: SourceAccess, metadata: SourceMetadata,
        files: BookFileStore): dev.kent.windbook.core.data.folders.FolderBookEnricher =
        dev.kent.windbook.folders.FolderCoverLoader(books, access, metadata, files)

    @Provides @Singleton
    fun folderScans(folders: FolderRepository, @ApplicationContext context: Context, scope: CoroutineScope,
        covers: dev.kent.windbook.core.data.folders.FolderBookEnricher): FolderScanCoordinator =
        FolderScanCoordinator(folders, FolderScanner(DocumentsTreeAccess(context.contentResolver)), scope, covers)

    @Provides
    fun pronunciationEngine(pronouncer: dev.kent.windbook.learning.Pronouncer): dev.kent.windbook.learning.PronunciationEngine = pronouncer

    @Provides @Singleton
    fun coverResumer(folders: FolderRepository, scans: FolderScanCoordinator, prefs: LibraryPreferences, importer: BookImporter):
        dev.kent.windbook.core.data.folders.CoverResumer = dev.kent.windbook.core.data.folders.CoverResumer(folders, scans) {
            dev.kent.windbook.core.data.folders.renewCovers(dev.kent.windbook.reader.COVER_READER_VERSION, prefs, folders, importer::fillMissingCovers)
        }

    @Provides @Singleton
    fun bookSources(db: WindBookDatabase, folders: FolderRepository): BookSourcesRepository =
        BookSourcesRepository(db, folders)

    @Provides @Singleton
    fun readingTests(@ApplicationContext context: Context): dev.kent.windbook.core.data.reading.ReadingTestsRepository =
        dev.kent.windbook.core.data.reading.ReadingTestsRepository(dev.kent.windbook.core.data.reading.ReadingTestsDatabase.create(context))

    @Provides @Singleton
    fun builtInTests(@ApplicationContext context: Context): dev.kent.windbook.learning.reading.BuiltInTests =
        dev.kent.windbook.learning.reading.BuiltInTests { context.assets.open("learn/reading-tests.json") }

    @Provides @Singleton
    fun grammarProgress(@ApplicationContext context: Context) = dev.kent.windbook.core.data.learning.GrammarProgress(context.libraryDataStore)

    @Provides
    fun readingClock(): dev.kent.windbook.learning.reading.ReadingClock = object : dev.kent.windbook.learning.reading.ReadingClock {
        override fun now() = System.currentTimeMillis()
        override fun elapsed() = android.os.SystemClock.elapsedRealtime()
    }

    @Provides @Singleton
    fun displayPreferences(db: WindBookDatabase): DisplayPreferencesRepository =
        DisplayPreferencesRepository(db.bookPreferencesDao())

    @Provides @Singleton
    fun libraryPreferences(@ApplicationContext context: Context): LibraryPreferences =
        LibraryPreferences(context.libraryDataStore)

    @Provides @Singleton
    fun importSources(@ApplicationContext context: Context): ImportSourceFactory =
        ContentResolverImportSourceFactory(context.contentResolver)

    @Provides @Singleton
    fun keyEventDispatcher(): KeyEventDispatcher = KeyEventDispatcher()

    @Provides @Singleton
    fun backupRepository(db: WindBookDatabase, @ApplicationContext context: Context, files: BookFileStore,
        scans: FolderScanCoordinator, prefs: LibraryPreferences,
        reading: dev.kent.windbook.core.data.reading.ReadingTestsRepository): dev.kent.windbook.core.data.backup.BackupRepository =
        dev.kent.windbook.core.data.backup.BackupRepository(db, context.libraryDataStore, files, scans, prefs, reading)

    @Provides @Singleton
    fun backupService(repository: dev.kent.windbook.core.data.backup.BackupRepository): dev.kent.windbook.backup.BackupService =
        dev.kent.windbook.backup.RepositoryBackupService(repository)

    @Provides @Singleton
    fun backupDocuments(@ApplicationContext context: Context): dev.kent.windbook.backup.BackupDocuments =
        dev.kent.windbook.backup.ResolverBackupDocuments(context.contentResolver)

    @Provides @Singleton
    fun appLocales(): AppLocaleController = AppCompatLocaleController()

    @Provides @Singleton
    fun appInfo(@ApplicationContext context: Context): AppInfo =
        AppInfo(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())
}

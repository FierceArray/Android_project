package com.findme.di

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import com.findme.AccountApi
import com.findme.FindMeApiService
import com.findme.FindMeDatabase
import com.findme.LostItemDao
import com.findme.LostItemsLocalDataSource
import com.findme.MIGRATION_1_2
import com.findme.MIGRATION_2_3
import com.findme.MainViewModel
import com.findme.MemoryTokenProvider
import com.findme.NetworkClock
import com.findme.NetworkReportsRepository
import com.findme.OfflineCatalogRepository
import com.findme.PublicApi
import com.findme.RemoteLostItemsDataSource
import com.findme.ReportsRepository
import com.findme.RoomLostItemsLocalDataSource
import com.findme.SystemNetworkClock
import com.findme.TokenProvider
import com.findme.UserPreferencesManager
import com.findme.createHttpClient
import com.findme.domain.CatalogRepository
import com.findme.domain.ConfirmDealCompletionUseCase
import com.findme.domain.SearchCatalogUseCase
import com.findme.domain.SubmitUserComplaintUseCase
import com.findme.domain.UserPreferencesUseCase
import com.findme.domain.VerifyPasswordUseCase
import com.findme.feature.search.domain.BlindMatchCatalogReader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.http.Url
import javax.inject.Singleton

class AppGraph(context: Context) {
    private val appContext = context.applicationContext
    private val db: FindMeDatabase = Room.databaseBuilder(
        appContext,
        FindMeDatabase::class.java,
        "findme_offline_database.db"
    )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()

    private val tokens = MemoryTokenProvider("token_nz_vitro")
    private val httpClient: HttpClient = createHttpClient(
        baseUrl = Url("https://api.findme.mephi.ru/v1/"),
        tokens = tokens
    )
    private val apiService = FindMeApiService(httpClient)
    private val localSource: LostItemsLocalDataSource = RoomLostItemsLocalDataSource(db.lostItemDao())
    private val remoteSource = RemoteLostItemsDataSource(apiService, SystemNetworkClock())
    private val preferencesManager = UserPreferencesManager(appContext)

    val catalogRepository: CatalogRepository = OfflineCatalogRepository(
        local = localSource,
        remote = remoteSource,
        preferencesManager = preferencesManager,
        tokens = tokens
    )

    val searchCatalogUseCase = SearchCatalogUseCase(catalogRepository)
    val confirmDealUseCase = ConfirmDealCompletionUseCase(catalogRepository)
    val submitComplaintUseCase = SubmitUserComplaintUseCase(catalogRepository)
    val verifyPasswordUseCase = VerifyPasswordUseCase(catalogRepository)
    val userPreferencesUseCase = UserPreferencesUseCase(catalogRepository)

    val mainViewModelFactory = CatalogViewModelFactory(
        repository = catalogRepository,
        searchUseCase = searchCatalogUseCase,
        confirmDealUseCase = confirmDealUseCase,
        submitComplaintUseCase = submitComplaintUseCase,
        verifyPasswordUseCase = verifyPasswordUseCase,
        userPreferencesUseCase = userPreferencesUseCase
    )
}

class CatalogViewModelFactory(
    private val repository: CatalogRepository,
    private val searchUseCase: SearchCatalogUseCase,
    private val confirmDealUseCase: ConfirmDealCompletionUseCase,
    private val submitComplaintUseCase: SubmitUserComplaintUseCase,
    private val verifyPasswordUseCase: VerifyPasswordUseCase,
    private val userPreferencesUseCase: UserPreferencesUseCase
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == MainViewModel::class.java)
        @Suppress("UNCHECKED_CAST")
        return MainViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = repository,
            searchCatalogUseCase = searchUseCase,
            confirmDealCompletionUseCase = confirmDealUseCase,
            submitUserComplaintUseCase = submitComplaintUseCase,
            verifyPasswordUseCase = verifyPasswordUseCase,
            userPreferencesUseCase = userPreferencesUseCase
        ) as T
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FindMeDatabase =
        Room.databaseBuilder(
            context,
            FindMeDatabase::class.java,
            "findme_offline_database.db"
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()

    @Provides
    fun provideLostItemDao(db: FindMeDatabase): LostItemDao =
        db.lostItemDao()
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    @AccountApi
    fun provideAccountHttpClient(tokens: TokenProvider): HttpClient =
        createHttpClient(
            baseUrl = Url("https://api.findme.mephi.ru/v1/"),
            tokens = tokens
        )

    @Provides
    @Singleton
    @PublicApi
    fun providePublicHttpClient(): HttpClient =
        createHttpClient(
            baseUrl = Url("https://public.findme.mephi.ru/v1/"),
            tokens = TokenProvider { null }
        )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryBindingsModule {
    @Binds
    @Singleton
    abstract fun bindCatalogRepository(
        impl: OfflineCatalogRepository
    ): CatalogRepository

    @Binds
    @Singleton
    abstract fun bindBlindMatchCatalogReader(
        impl: OfflineCatalogRepository
    ): BlindMatchCatalogReader

    @Binds
    @Singleton
    abstract fun bindReportsRepository(
        impl: NetworkReportsRepository
    ): ReportsRepository

    @Binds
    @Singleton
    abstract fun bindLocalDataSource(
        impl: RoomLostItemsLocalDataSource
    ): LostItemsLocalDataSource

    @Binds
    @Singleton
    abstract fun bindTokenProvider(
        impl: MemoryTokenProvider
    ): TokenProvider

    @Binds
    abstract fun bindNetworkClock(
        impl: SystemNetworkClock
    ): NetworkClock
}
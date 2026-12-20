package com.findme

import androidx.lifecycle.SavedStateHandle
import com.findme.domain.CatalogRepository
import com.findme.domain.ConfirmDealCompletionUseCase
import com.findme.domain.DealTransitionOutcome
import com.findme.domain.SaveReportUseCase
import com.findme.domain.SearchCatalogUseCase
import com.findme.domain.SubmitUserComplaintUseCase
import com.findme.domain.UserPreferencesUseCase
import com.findme.domain.VerifyPasswordUseCase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogDomainAndViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sampleFoundPhone = LostItem(
        id = "found_1",
        type = ItemType.FOUND,
        category = "Найдена электроника",
        description = "Смартфон у метро Бауманская",
        location = "Район ст. м. Бауманская",
        createdAtMillis = 1_762_516_800_000L,
        ownerEmail = "a.smirnov@mephi.ru",
        isMine = false,
        isVerified = true,
        iconType = IconCategory.ELECTRONICS
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun retryAfterErrorShowsLoadingThenLoadsContent() = runTest(testDispatcher) {
        val fakeRepo = FakeCatalogRepository(initialItems = listOf(sampleFoundPhone))
        fakeRepo.nextSearchError = NetworkError.Unavailable

        val viewModel = MainViewModel(
            savedStateHandle = SavedStateHandle(),
            repository = fakeRepo,
            searchCatalogUseCase = SearchCatalogUseCase(fakeRepo),
            confirmDealCompletionUseCase = ConfirmDealCompletionUseCase(fakeRepo),
            submitUserComplaintUseCase = SubmitUserComplaintUseCase(fakeRepo),
            verifyPasswordUseCase = VerifyPasswordUseCase(fakeRepo),
            userPreferencesUseCase = UserPreferencesUseCase(fakeRepo)
        )
        viewModel.cancelStalenessWatcher()

        advanceTimeBy(500)
        runCurrent()
        assertEquals(FeedState.Error(NetworkError.Unavailable), viewModel.uiState.value.feedState)

        fakeRepo.nextSearchError = null
        fakeRepo.searchDelayMillis = 1_000L

        viewModel.onAction(MainAction.RetryLoad)
        runCurrent()
        assertEquals(FeedState.Loading, viewModel.uiState.value.feedState)

        advanceTimeBy(1_200)
        runCurrent()
        val content = viewModel.uiState.value.feedState as FeedState.Content
        assertEquals(listOf(sampleFoundPhone), content.items)
    }

    @Test
    fun twoSidedDealCompletionArchivesItemAndAwardsTrustPoints() = runTest(testDispatcher) {
        val fakeRepo = FakeCatalogRepository(initialItems = listOf(sampleFoundPhone))
        val confirmDeal = ConfirmDealCompletionUseCase(fakeRepo)
        val searchCatalog = SearchCatalogUseCase(fakeRepo)

        val firstStep = confirmDeal(
            itemId = sampleFoundPhone.id,
            actingUserEmail = "nz.vitro@gmail.com",
            actingUserName = "Анастасия Зотова"
        )
        assertEquals(DealTransitionOutcome.PROPOSED_WAITING_PEER, firstStep)
        assertEquals(DealStage.PROPOSED_BY_PEER, fakeRepo.getDealStage(sampleFoundPhone.id))

        val secondStep = confirmDeal(
            itemId = sampleFoundPhone.id,
            actingUserEmail = "a.smirnov@mephi.ru",
            actingUserName = "Алексей Смирнов"
        )
        assertEquals(DealTransitionOutcome.COMPLETED_AND_ARCHIVED, secondStep)
        assertEquals(DealStage.ARCHIVED_374FZ, fakeRepo.getDealStage(sampleFoundPhone.id))
        assertEquals(170, fakeRepo.getProfileStatsForUser("nz.vitro@gmail.com").trustPoints)
        assertEquals(545, fakeRepo.getProfileStatsForUser("a.smirnov@mephi.ru").trustPoints)

        val request = SearchRequest(
            role = AppRole.LOST_SOMETHING,
            query = "",
            category = null,
            onlyMine = false,
            sortOrder = SortOrder.NEWEST_FIRST
        )
        val result = searchCatalog(request) as LoadResult.Success
        assertTrue(result.value.items.isEmpty())
    }

    @Test
    fun saveReportUseCaseRejectsBlankTitle() {
        val fakeRepo = FakeCatalogRepository()
        val saveReport = SaveReportUseCase(fakeRepo)

        assertThrows(IllegalArgumentException::class.java) {
            saveReport(
                existingId = null,
                type = ItemType.LOST,
                categoryTitle = "   ",
                description = "Серый смартфон",
                location = "Каширская",
                iconType = IconCategory.ELECTRONICS,
                photoAttachment = PhotoAttachment.PHONE_PHOTO,
                customPhotoPath = null,
                changeNote = "",
                secretMarks = "Царапина"
            )
        }
    }

    @Test
    fun saveReportUseCaseStripsPhotoAndSecretMarksForFoundItems() {
        val fakeRepo = FakeCatalogRepository()
        val saveReport = SaveReportUseCase(fakeRepo)

        val saved = saveReport(
            existingId = null,
            type = ItemType.FOUND,
            categoryTitle = "Найден смартфон",
            description = "В чехле",
            location = "Бауманская",
            iconType = IconCategory.ELECTRONICS,
            photoAttachment = PhotoAttachment.CUSTOM_URI,
            customPhotoPath = "/data/user/0/com.findme/files/attachments/photo.jpg",
            changeNote = "",
            secretMarks = "Код 1234"
        )

        assertEquals(PhotoAttachment.NONE, saved.photoAttachment)
        assertNull(saved.customPhotoPath)
        assertNull(saved.secretMarks)
    }

    @Test
    fun firstComplaintFlagsForModeratorAndFifthTriggersAutoBan() {
        val fakeRepo = FakeCatalogRepository(initialItems = listOf(sampleFoundPhone))
        val submitComplaint = SubmitUserComplaintUseCase(fakeRepo)

        val bannedAfterFirst = submitComplaint(sampleFoundPhone.id, "nz.vitro@gmail.com")
        assertFalse(bannedAfterFirst)
        assertTrue(fakeRepo.reportedItemIds.value.contains(sampleFoundPhone.id))
        assertFalse(fakeRepo.isAccountBanned(sampleFoundPhone.ownerEmail))

        repeat(3) {
            assertFalse(submitComplaint(sampleFoundPhone.id, "nz.vitro@gmail.com"))
        }

        val bannedAfterFifth = submitComplaint(sampleFoundPhone.id, "nz.vitro@gmail.com")
        assertTrue(bannedAfterFifth)
        assertTrue(fakeRepo.isAccountBanned(sampleFoundPhone.ownerEmail))
    }

    @Test
    fun verifyPasswordUseCaseDelegatesTrimmedEmailOnceWithMockK() {
        val repository = mockk<CatalogRepository>()
        every { repository.verifyAccountPassword("nz.vitro@gmail.com", "findme2026") } returns true
        val useCase = VerifyPasswordUseCase(repository)

        val valid = useCase.verifyLogin("  nz.vitro@gmail.com  ", "findme2026")

        assertTrue(valid)
        verify(exactly = 1) {
            repository.verifyAccountPassword("nz.vitro@gmail.com", "findme2026")
        }
    }

    @Test
    fun mapsValidLostItemDtoToDomainModel() {
        val dto = LostItemDto(
            id = "lost_7",
            type = "lost",
            category = "Потерян рюкзак",
            description = "Чёрный рюкзак",
            location = "Парк Горького",
            createdAtMillis = 1_762_516_800_000L,
            ownerEmail = "nz.vitro@gmail.com",
            isMine = true,
            isVerified = true,
            photoAttachment = "KEYS_PHOTO",
            iconCategory = "OTHER"
        )

        val domain = dto.toDomain()

        assertEquals("lost_7", domain.id)
        assertEquals(ItemType.LOST, domain.type)
        assertEquals("Потерян рюкзак", domain.category)
        assertEquals(PhotoAttachment.KEYS_PHOTO, domain.photoAttachment)
        assertEquals(IconCategory.OTHER, domain.iconType)
    }

    @Test
    fun throwsInvalidPayloadExceptionWhenDtoHasInvalidTypeOrBlankId() {
        val invalidDto = LostItemDto(
            id = "",
            type = "unknown_type",
            category = "Электроника",
            description = null,
            location = "МИФИ",
            createdAtMillis = 0L,
            iconCategory = "ELECTRONICS"
        )

        assertThrows(InvalidPayloadException::class.java) {
            invalidDto.toDomain()
        }
    }
}
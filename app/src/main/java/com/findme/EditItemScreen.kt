package com.findme

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.findme.domain.CatalogRepository
import com.findme.domain.SaveReportUseCase
import com.findme.ui.theme.AppDimens
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class EditItemViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: CatalogRepository,
    private val saveReportUseCase: SaveReportUseCase
) : ViewModel() {

    val initialized = savedState.getStateFlow("initialized", false)
    val itemTypeName = savedState.getStateFlow("type", ItemType.LOST.name)
    val categoryTitle = savedState.getStateFlow("title", "")
    val location = savedState.getStateFlow("location", "")
    val description = savedState.getStateFlow("description", "")
    val secretMarks = savedState.getStateFlow("secretMarks", "")
    val changeNote = savedState.getStateFlow("changeNote", "")
    val iconCategoryName = savedState.getStateFlow("iconCategory", IconCategory.ELECTRONICS.name)
    val photoAttachmentName = savedState.getStateFlow("photo", PhotoAttachment.NONE.name)
    val customPhotoPath = savedState.getStateFlow<String?>("customPhotoPath", null)

    private var initialSnapshot: String = ""
    private var loadedKey: String = ""

    fun initIfNeeded(itemId: String?, defaultTypeSegment: String) {
        val currentKey = "${itemId ?: "new"}_$defaultTypeSegment"
        val existing = itemId?.let { repository.getItemById(it) }
        val defaultType = if (defaultTypeSegment == ItemType.FOUND.pathSegment) {
            ItemType.FOUND
        } else {
            ItemType.LOST
        }

        if (!initialized.value || loadedKey != currentKey) {
            loadedKey = currentKey
            if (existing != null) {
                savedState["type"] = existing.type.name
                savedState["title"] = existing.category
                savedState["location"] = existing.location
                savedState["description"] = existing.description
                savedState["secretMarks"] = existing.secretMarks ?: ""
                savedState["changeNote"] = existing.changeNote ?: ""
                savedState["iconCategory"] = existing.iconType.name
                savedState["photo"] = if (existing.type == ItemType.LOST) {
                    existing.photoAttachment.name
                } else {
                    PhotoAttachment.NONE.name
                }
                savedState["customPhotoPath"] = if (existing.type == ItemType.LOST) {
                    existing.customPhotoPath
                } else {
                    null
                }
            } else {
                savedState["type"] = defaultType.name
                savedState["title"] = ""
                savedState["location"] = ""
                savedState["description"] = ""
                savedState["secretMarks"] = ""
                savedState["changeNote"] = ""
                savedState["iconCategory"] = IconCategory.ELECTRONICS.name
                savedState["photo"] = PhotoAttachment.NONE.name
                savedState["customPhotoPath"] = null
            }
            savedState["initialized"] = true
        }

        initialSnapshot = if (existing != null) {
            "${existing.type.name}|${existing.category}|${existing.location}|${existing.description}|${existing.secretMarks ?: ""}|${existing.iconType.name}|${existing.photoAttachment.name}|${existing.customPhotoPath ?: ""}"
        } else {
            "${defaultType.name}|||||${IconCategory.ELECTRONICS.name}|${PhotoAttachment.NONE.name}|"
        }
    }

    fun hasUnsavedChanges(): Boolean {
        val current = "${itemTypeName.value}|${categoryTitle.value}|${location.value}|${description.value}|${secretMarks.value}|${iconCategoryName.value}|${photoAttachmentName.value}|${customPhotoPath.value ?: ""}"
        return current != initialSnapshot || changeNote.value.isNotBlank()
    }

    fun saveReport(
        existingId: String?,
        type: ItemType,
        categoryTitle: String,
        description: String,
        location: String,
        iconType: IconCategory,
        photoAttachment: PhotoAttachment,
        customPhotoPath: String?,
        changeNote: String,
        secretMarks: String
    ): LostItem {
        val allowedPhoto = if (type == ItemType.LOST) photoAttachment else PhotoAttachment.NONE
        val allowedCustomPath = if (type == ItemType.LOST) customPhotoPath else null
        return saveReportUseCase(
            existingId = existingId,
            type = type,
            categoryTitle = categoryTitle,
            description = description,
            location = location,
            iconType = iconType,
            photoAttachment = allowedPhoto,
            customPhotoPath = allowedCustomPath,
            changeNote = changeNote,
            secretMarks = if (type == ItemType.LOST) secretMarks else ""
        )
    }

    fun onTypeChange(type: ItemType) {
        savedState["type"] = type.name
        if (type == ItemType.FOUND) {
            savedState["photo"] = PhotoAttachment.NONE.name
            savedState["customPhotoPath"] = null
            savedState["secretMarks"] = ""
        }
    }

    fun onTitleChange(value: String) {
        savedState["title"] = value
    }

    fun onLocationChange(value: String) {
        savedState["location"] = value
    }

    fun onDescriptionChange(value: String) {
        savedState["description"] = value
    }

    fun onSecretMarksChange(value: String) {
        savedState["secretMarks"] = value
    }

    fun onChangeNoteChange(value: String) {
        savedState["changeNote"] = value
    }

    fun onIconCategoryChange(category: IconCategory) {
        savedState["iconCategory"] = category.name
    }

    fun onPhotoChange(photo: PhotoAttachment) {
        savedState["photo"] = photo.name
        if (photo != PhotoAttachment.CUSTOM_URI) {
            savedState["customPhotoPath"] = null
        }
    }

    fun onCustomPhotoImported(path: String) {
        savedState["customPhotoPath"] = path
        savedState["photo"] = PhotoAttachment.CUSTOM_URI.name
    }

    fun clearCustomPhoto() {
        savedState["customPhotoPath"] = null
        savedState["photo"] = PhotoAttachment.NONE.name
    }
}

@Composable
fun EditItemRouteScreen(
    itemId: String?,
    defaultTypeSegment: String,
    foldPosture: FoldPosture,
    onSaved: (LostItem) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    vm: EditItemViewModel = hiltViewModel(key = itemId ?: "create_$defaultTypeSegment")
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(itemId, defaultTypeSegment) {
        vm.initIfNeeded(itemId, defaultTypeSegment)
    }

    val typeName by vm.itemTypeName.collectAsStateWithLifecycle()
    val title by vm.categoryTitle.collectAsStateWithLifecycle()
    val location by vm.location.collectAsStateWithLifecycle()
    val description by vm.description.collectAsStateWithLifecycle()
    val secretMarks by vm.secretMarks.collectAsStateWithLifecycle()
    val changeNote by vm.changeNote.collectAsStateWithLifecycle()
    val iconCategoryName by vm.iconCategoryName.collectAsStateWithLifecycle()
    val photoName by vm.photoAttachmentName.collectAsStateWithLifecycle()
    val customPhotoPath by vm.customPhotoPath.collectAsStateWithLifecycle()

    val itemType = runCatching { ItemType.valueOf(typeName) }.getOrDefault(ItemType.LOST)
    val iconCategory = runCatching { IconCategory.valueOf(iconCategoryName) }.getOrDefault(IconCategory.ELECTRONICS)
    val photoAttachment = runCatching { PhotoAttachment.valueOf(photoName) }.getOrDefault(PhotoAttachment.NONE)

    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    var photoImportError by rememberSaveable { mutableStateOf(false) }
    var cameraGranted by rememberSaveable {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    var lastRequestDenied by rememberSaveable { mutableStateOf(false) }
    var showCameraRationale by rememberSaveable { mutableStateOf(false) }
    var showSettingsOption by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val grantedNow = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        cameraGranted = grantedNow
        if (grantedNow) {
            lastRequestDenied = false
            showSettingsOption = false
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val result = PhotoAttachmentStorage.importLostItemPhoto(context, uri)
                result.onSuccess { savedPath ->
                    photoImportError = false
                    vm.onCustomPhotoImported(savedPath)
                }.onFailure {
                    photoImportError = true
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            coroutineScope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
                        val file = File(dir, "camera_lost_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(file).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        }
                        file.absolutePath
                    }.getOrNull()
                }
                if (savedPath != null) {
                    photoImportError = false
                    vm.onCustomPhotoImported(savedPath)
                } else {
                    photoImportError = true
                }
            }
        }
    }

    val launchCameraSafely = {
        val hasCameraHardware = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_CAMERA_ANY
        )
        if (hasCameraHardware) {
            try {
                takePictureLauncher.launch(null)
            } catch (_: SecurityException) {
                showSettingsOption = true
            } catch (_: Exception) {
                photoImportError = true
            }
        } else {
            photoImportError = true
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        lastRequestDenied = !granted
        if (granted) {
            showSettingsOption = false
            launchCameraSafely()
        } else {
            val canShowRationale = activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.CAMERA
                    )
            if (!canShowRationale) {
                showSettingsOption = true
            }
        }
    }

    val onCameraCaptureClick = {
        val camera = Manifest.permission.CAMERA
        when {
            ContextCompat.checkSelfPermission(context, camera) ==
                    PackageManager.PERMISSION_GRANTED -> {
                launchCameraSafely()
            }
            activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                camera
            ) -> {
                showCameraRationale = true
            }
            lastRequestDenied -> {
                showSettingsOption = true
            }
            else -> {
                cameraPermissionLauncher.launch(camera)
            }
        }
    }

    if (showCameraRationale) {
        AlertDialog(
            onDismissRequest = { showCameraRationale = false },
            title = { Text(stringResource(R.string.camera_rationale_title)) },
            text = { Text(stringResource(R.string.camera_rationale_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraRationale = false
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                ) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCameraRationale = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val attemptClose = {
        if (vm.hasUnsavedChanges()) {
            showExitDialog = true
        } else {
            onCancel()
        }
    }

    BackHandler(enabled = vm.hasUnsavedChanges()) {
        showExitDialog = true
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(stringResource(R.string.dialog_exit_title)) },
            text = { Text(stringResource(R.string.dialog_exit_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitDialog = false
                        onCancel()
                    }
                ) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(stringResource(R.string.action_stay))
                }
            }
        )
    }

    val isEditMode = itemId != null
    val canSave = title.isNotBlank() && location.isNotBlank() && description.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(AppDimens.paddingMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = attemptClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = if (isEditMode) {
                    stringResource(R.string.edit_title_update)
                } else {
                    stringResource(R.string.edit_title_create)
                },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingMedium)
        ) {
            if (!isEditMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    FilterChip(
                        selected = itemType == ItemType.LOST,
                        onClick = { vm.onTypeChange(ItemType.LOST) },
                        label = { Text(stringResource(R.string.edit_type_lost)) }
                    )

                    FilterChip(
                        selected = itemType == ItemType.FOUND,
                        onClick = { vm.onTypeChange(ItemType.FOUND) },
                        label = { Text(stringResource(R.string.edit_type_found)) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
            ) {
                FilterChip(
                    selected = iconCategory == IconCategory.ELECTRONICS,
                    onClick = { vm.onIconCategoryChange(IconCategory.ELECTRONICS) },
                    label = { Text(stringResource(R.string.filter_electronics)) }
                )

                FilterChip(
                    selected = iconCategory == IconCategory.PET,
                    onClick = { vm.onIconCategoryChange(IconCategory.PET) },
                    label = { Text(stringResource(R.string.filter_pets)) }
                )

                FilterChip(
                    selected = iconCategory == IconCategory.DOCUMENT,
                    onClick = { vm.onIconCategoryChange(IconCategory.DOCUMENT) },
                    label = { Text(stringResource(R.string.filter_documents)) }
                )

                FilterChip(
                    selected = iconCategory == IconCategory.OTHER,
                    onClick = { vm.onIconCategoryChange(IconCategory.OTHER) },
                    label = { Text(stringResource(R.string.filter_other)) }
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = vm::onTitleChange,
                label = { Text(stringResource(R.string.edit_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AppDimens.radiusMedium)
            )

            OutlinedTextField(
                value = location,
                onValueChange = vm::onLocationChange,
                label = { Text(stringResource(R.string.edit_field_location)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AppDimens.radiusMedium)
            )

            OutlinedTextField(
                value = description,
                onValueChange = vm::onDescriptionChange,
                label = { Text(stringResource(R.string.edit_field_description)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AppDimens.radiusMedium)
            )

            if (itemType == ItemType.LOST) {
                OutlinedTextField(
                    value = secretMarks,
                    onValueChange = vm::onSecretMarksChange,
                    label = { Text(stringResource(R.string.edit_field_secret_marks)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )
            }

            if (isEditMode) {
                OutlinedTextField(
                    value = changeNote,
                    onValueChange = vm::onChangeNoteChange,
                    label = { Text(stringResource(R.string.edit_field_change_note)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppDimens.radiusMedium)
                )
            }

            if (itemType == ItemType.LOST) {
                Text(
                    text = stringResource(R.string.edit_photo_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    Button(
                        onClick = {
                            pickPhotoLauncher.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.background,
                            modifier = Modifier.size(AppDimens.iconSmall)
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Text(
                            text = stringResource(R.string.photo_picker_action_gallery),
                            color = MaterialTheme.colorScheme.background
                        )
                    }

                    OutlinedButton(
                        onClick = onCameraCaptureClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddAPhoto,
                            contentDescription = null,
                            modifier = Modifier.size(AppDimens.iconSmall)
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Text(stringResource(R.string.photo_picker_action_camera))
                    }
                }

                if (showSettingsOption && !cameraGranted) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(AppDimens.radiusMedium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                        ) {
                            Text(
                                text = stringResource(R.string.camera_denied_fallback_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(AppDimens.iconSmall)
                                )

                                Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                                Text(stringResource(R.string.action_open_app_settings))
                            }
                        }
                    }
                }

                if (photoImportError) {
                    Text(
                        text = stringResource(R.string.photo_import_error_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                val selectedPath = customPhotoPath
                if (!selectedPath.isNullOrBlank()) {
                    Card(
                        shape = RoundedCornerShape(AppDimens.radiusMedium),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                        ) {
                            LostItemAttachedPhotoView(filePath = selectedPath)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.photo_attached_custom_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )

                                TextButton(onClick = vm::clearCustomPhoto) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(AppDimens.iconSmall)
                                    )

                                    Spacer(modifier = Modifier.width(AppDimens.radiusSmall))

                                    Text(stringResource(R.string.action_delete_item))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
                ) {
                    PhotoOptionCard(
                        label = stringResource(R.string.photo_none),
                        icon = Icons.Default.HideImage,
                        selected = photoAttachment == PhotoAttachment.NONE,
                        onClick = { vm.onPhotoChange(PhotoAttachment.NONE) }
                    )

                    PhotoOptionCard(
                        label = stringResource(R.string.photo_phone),
                        icon = Icons.Default.PhoneAndroid,
                        selected = photoAttachment == PhotoAttachment.PHONE_PHOTO,
                        onClick = { vm.onPhotoChange(PhotoAttachment.PHONE_PHOTO) }
                    )

                    PhotoOptionCard(
                        label = stringResource(R.string.photo_pet),
                        icon = Icons.Default.Pets,
                        selected = photoAttachment == PhotoAttachment.PET_PHOTO,
                        onClick = { vm.onPhotoChange(PhotoAttachment.PET_PHOTO) }
                    )

                    PhotoOptionCard(
                        label = stringResource(R.string.photo_docs),
                        icon = Icons.Default.Description,
                        selected = photoAttachment == PhotoAttachment.DOCS_PHOTO,
                        onClick = { vm.onPhotoChange(PhotoAttachment.DOCS_PHOTO) }
                    )

                    PhotoOptionCard(
                        label = stringResource(R.string.photo_keys),
                        icon = Icons.Default.Key,
                        selected = photoAttachment == PhotoAttachment.KEYS_PHOTO,
                        onClick = { vm.onPhotoChange(PhotoAttachment.KEYS_PHOTO) }
                    )
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ),
                    shape = RoundedCornerShape(AppDimens.radiusMedium),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(AppDimens.paddingBannerIcon),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(AppDimens.paddingSmall))

                        Text(
                            text = stringResource(R.string.found_photo_disabled_blind_search),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (foldPosture == FoldPosture.TABLETOP) {
            Spacer(modifier = Modifier.height(AppDimens.paddingLarge))
        } else {
            Spacer(modifier = Modifier.height(AppDimens.paddingMedium))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.paddingSmall)
        ) {
            OutlinedButton(
                onClick = attemptClose,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_cancel))
            }

            Button(
                onClick = {
                    val saved = vm.saveReport(
                        existingId = itemId,
                        type = itemType,
                        categoryTitle = title,
                        description = description,
                        location = location,
                        iconType = iconCategory,
                        photoAttachment = photoAttachment,
                        customPhotoPath = customPhotoPath,
                        changeNote = changeNote,
                        secretMarks = secretMarks
                    )
                    onSaved(saved)
                },
                enabled = canSave,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(
                    text = stringResource(R.string.action_save),
                    color = MaterialTheme.colorScheme.background
                )
            }
        }
    }
}

@Composable
private fun PhotoOptionCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(AppDimens.radiusMedium),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = Modifier
            .clip(RoundedCornerShape(AppDimens.radiusMedium))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.RadioButton }
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.paddingMedium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(AppDimens.iconTouchTarget)
                    .clip(RoundedCornerShape(AppDimens.radiusSmall))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(AppDimens.paddingSmall))

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
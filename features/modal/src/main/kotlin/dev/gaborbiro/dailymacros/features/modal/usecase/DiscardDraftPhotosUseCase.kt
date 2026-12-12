package dev.gaborbiro.dailymacros.features.modal.usecase

import dev.gaborbiro.dailymacros.features.shared.di.ApplicationScope
import dev.gaborbiro.dailymacros.repositories.records.domain.RecordsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Deletes the photos of a meal that was never saved, keeping any that another meal uses (a photo
 * reused from an earlier meal still belongs to it). Runs in the application scope because the
 * screen is closing as this starts.
 */
class DiscardDraftPhotosUseCase @Inject constructor(
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val recordsRepository: RecordsRepository,
) {

    fun execute(imageFilenames: List<String>) {
        if (imageFilenames.isEmpty()) return
        applicationScope.launch {
            imageFilenames.forEach { recordsRepository.deleteImageIfUnused(it) }
        }
    }
}

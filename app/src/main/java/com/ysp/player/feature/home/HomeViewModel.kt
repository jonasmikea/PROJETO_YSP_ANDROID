package com.ysp.player.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ysp.player.core.database.SearchHistoryDao
import com.ysp.player.core.database.SearchHistoryEntity
import com.ysp.player.core.engine.UrlDetector
import com.ysp.player.core.engine.YoutubeDLEngine
import com.ysp.player.core.model.SearchResultItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<SearchResultItem> = emptyList(),
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val youtubeDLEngine: YoutubeDLEngine,
    private val searchHistoryDao: SearchHistoryDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = searchHistoryDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null) }
    }

    fun submitQuery(onDirectUrl: (String) -> Unit) {
        val raw = _uiState.value.query.trim()
        if (raw.isBlank()) return

        val extractedUrl = UrlDetector.extractFirstUrl(raw)
        if (extractedUrl != null) {
            onDirectUrl(extractedUrl)
            return
        }

        performSearch(raw)
    }

    fun performSearch(term: String) {
        val clean = term.trim()
        if (clean.isBlank()) return
        _uiState.update {
            it.copy(
                query = clean,
                isSearching = true,
                errorMessage = null,
                hasSearched = true
            )
        }
        viewModelScope.launch {
            searchHistoryDao.upsert(SearchHistoryEntity(query = clean))
            val result = youtubeDLEngine.searchYouTube(clean, limit = 15)
            result.fold(
                onSuccess = { items ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            results = items,
                            errorMessage = if (items.isEmpty()) "Nenhum resultado encontrado." else null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = err.message?.take(160) ?: "Erro ao buscar vídeos."
                        )
                    }
                }
            )
        }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch {
            searchHistoryDao.delete(query)
        }
    }

    fun clearResults() {
        _uiState.update { HomeUiState() }
    }
}

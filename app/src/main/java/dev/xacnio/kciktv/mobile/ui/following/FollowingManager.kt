/**
 * File: FollowingManager.kt
 *
 * Description: Manages business logic, state, and UI interactions for Following.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.following

import android.content.res.ColorStateList
import android.graphics.Color
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.shared.util.Constants
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.util.CategoryUtils
import dev.xacnio.kciktv.shared.util.ShimmerDrawable
import dev.xacnio.kciktv.shared.util.dpToPx
import dev.xacnio.kciktv.shared.util.ThumbnailCacheHelper
import jp.wasabeef.glide.transformations.BlurTransformation
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.xacnio.kciktv.mobile.ui.browse.BrowseManager
import dev.xacnio.kciktv.shared.data.model.ChannelVideo
import dev.xacnio.kciktv.shared.data.model.TopCategory
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.ui.adapter.FollowingCategoriesAdapter
import dev.xacnio.kciktv.shared.ui.adapter.OfflineChannelAdapter
import dev.xacnio.kciktv.shared.ui.following.FavoriteChannelsPolicy
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.worker.NotificationWorkScheduler

class FollowingManager(private val activity: MobilePlayerActivity) {
    private val binding = activity.binding
    private val prefs = activity.prefs
    private val repository = activity.repository

    private val loadTracker = FollowingListLoadTracker()
    private var cachedOwnerKey: String? = null
    private var activeCategoriesGeneration = 0L
    private var followingLoadJob: Job? = null
    private var followedCategoriesJob: Job? = null
    private var followingLiveChannelsList = mutableListOf<ChannelItem>()
    private var followingOfflineChannelsList = mutableListOf<ChannelItem>()
    private var followingLiveAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>? = null
    private var followingOfflineAdapter: dev.xacnio.kciktv.shared.ui.adapter.OfflineChannelAdapter? = null
    private var followingCategoriesAdapter: dev.xacnio.kciktv.shared.ui.adapter.FollowingCategoriesAdapter? = null

    private val TAG = "FollowingManager"

    init {
        bindFollowingLoginButton()
    }

    private fun bindFollowingLoginButton() {
        binding.followingScreenContainer.followingLoginButton.setOnClickListener {
            val intent = android.content.Intent(activity, dev.xacnio.kciktv.mobile.LoginActivity::class.java)
            activity.startActivity(intent)
        }
    }

    private fun applyEmptyStateUi(showEmptyContainer: Boolean) {
        val container = binding.followingScreenContainer
        val isSignedIn = prefs.isLoggedIn && !prefs.authToken.isNullOrBlank()
        val ui = resolveFollowingEmptyStateUi(
            isLoggedIn = isSignedIn,
            showEmptyContainer = showEmptyContainer
        )
        container.followingEmptyState.visibility = if (ui.showEmptyContainer) View.VISIBLE else View.GONE
        container.followingEmptyStateText.text = activity.getString(
            when (ui.mode) {
                FollowingEmptyStateMode.LOGIN_REQUIRED -> R.string.login_required_following
                FollowingEmptyStateMode.NO_FOLLOWED_CHANNELS -> R.string.following_empty_state
            }
        )
        container.followingLoginButton.visibility = if (ui.showLoginButton) View.VISIBLE else View.GONE
    }

    fun showFollowingScreen() {
        // Only pause player if NOT in mini-player mode
        if (!activity.miniPlayerManager.isMiniPlayerMode) {
            activity.ivsPlayer?.pause()
        }
        
        // Show following screen, hide others
        binding.mobileHeader.visibility = View.VISIBLE
        binding.followingScreenContainer.root.visibility = View.VISIBLE
        binding.homeScreenContainer.root.visibility = View.GONE
        binding.browseScreenContainer.root.visibility = View.GONE
        binding.searchContainer.visibility = View.GONE
        binding.channelProfileContainer.root.visibility = View.GONE
        if (!activity.miniPlayerManager.isMiniPlayerMode) {
            binding.playerScreenContainer.visibility = View.GONE
            activity.updatePiPUi()
        }
        activity.updateNavigationBarColor(false) // Transparent for following screen
        activity.isHomeScreenVisible = false
        activity.setCurrentScreen(MobilePlayerActivity.AppScreen.FOLLOWING)
        
        // Setup listeners (only once)
        setupFollowingScreen()
        syncOwnerOrClear()
        
        // Check Login Status for UI Setup
        val container = binding.followingScreenContainer
        container.followingSwipeRefresh.visibility = View.VISIBLE
        container.followingSwipeRefresh.isEnabled = true
        
        if (!prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
            // Show Login Required UI
            applyEmptyStateUi(showEmptyContainer = true)
            
            // Hide Content (but NOT Continue Watching container specifically, let loadContinueWatching handle it)
            container.followingLiveSection.visibility = View.GONE
            container.followingOfflineSection.visibility = View.GONE
            container.followingCategoriesSection.visibility = View.GONE
            container.followingShimmerLayout.root.visibility = View.GONE
            
        } else {
            // Logged In - Reset UI state according to current login state
            val showEmpty = activity.followingDataLoaded &&
                followingLiveChannelsList.isEmpty() &&
                followingOfflineChannelsList.isEmpty()
            applyEmptyStateUi(showEmptyContainer = showEmpty)
        }
        
        // Only load data if not already loaded (pull-to-refresh still works)
        if (!activity.followingDataLoaded) {
            loadFollowingData()
        }
        
        // Always load continue watching (it handles visibility internally)
        if (!activity.miniPlayerManager.isMiniPlayerMode) {
            loadContinueWatching()
        }
    }

    private fun setupFollowingScreen() {
        val container = binding.followingScreenContainer
        bindFollowingLoginButton()
        
        // Swipe refresh
        container.followingSwipeRefresh.setOnRefreshListener {
            loadTracker.nextCursor = null
            loadFollowingData()
        }
        
        // Load more button
        container.followingLoadMoreButton.setOnClickListener {
            loadFollowingData(isLoadMore = true)
        }
        
        // Bottom Nav Sync handled by MobilePlayerActivity
        
        if (activity.binding.mainBottomNavigation.selectedItemId != R.id.nav_following) {
            activity.isNavigationProgrammatic = true
            activity.binding.mainBottomNavigation.selectedItemId = R.id.nav_following
            activity.isNavigationProgrammatic = false
        }

        applyTheme(ThemeEngine.resolve(activity, prefs))
    }

    fun applyTheme(palette: AppThemePalette) {
        ThemeEngine.applyToViewTree(binding.followingScreenContainer.root, palette)
        followingOfflineAdapter?.updateThemeColor(palette.accent)
        (followingLiveAdapter as? dev.xacnio.kciktv.shared.ui.adapter.MobileChannelAdapter)?.updateTheme(palette)
            ?: followingLiveAdapter?.notifyDataSetChanged()
        followingCategoriesAdapter?.notifyDataSetChanged()
        val container = binding.followingScreenContainer
        container.followingSwipeRefresh.setColorSchemeColors(palette.accent)
        container.followingLoginButton.backgroundTintList = ColorStateList.valueOf(palette.accent)
        container.followingLoginButton.setTextColor(palette.onAccent)
    }

    private fun currentOwnerKey(): String? =
        if (prefs.isLoggedIn) PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
        else null

    private fun syncOwnerOrClear(): String? {
        val currentOwner = currentOwnerKey()
        if (currentOwner != cachedOwnerKey) {
            clearForAccountChange()
        }
        return currentOwner
    }

    private fun isFollowingScreenActive(): Boolean =
        activity.currentScreen == MobilePlayerActivity.AppScreen.FOLLOWING &&
            binding.followingScreenContainer.root.visibility == View.VISIBLE

    private fun applyHasFollowedUpdate(update: FollowingHasFollowedUpdate) {
        when (update) {
            FollowingHasFollowedUpdate.SET_TRUE ->
                NotificationWorkScheduler.updateHasFollowedChannels(activity, true, prefs)
            FollowingHasFollowedUpdate.SET_FALSE ->
                NotificationWorkScheduler.updateHasFollowedChannels(activity, false, prefs)
            FollowingHasFollowedUpdate.UNCHANGED -> Unit
        }
    }

    private fun resetLoadingUiAfterCancellation() {
        val container = binding.followingScreenContainer
        container.followingSwipeRefresh.isRefreshing = false
        container.followingShimmerLayout.root.visibility = View.GONE
        container.followingLoadMoreSpinner.visibility = View.GONE
        if (loadTracker.nextCursor != null) {
            container.followingLoadMoreButton.visibility = View.VISIBLE
            container.followingLoadMoreButton.isEnabled = true
            container.followingLoadMoreButton.setText(R.string.load_more)
        } else {
            container.followingLoadMoreButton.visibility = View.GONE
        }
    }

    fun clearForAccountChange() {
        followingLoadJob?.cancel()
        followingLoadJob = null
        followedCategoriesJob?.cancel()
        followedCategoriesJob = null
        loadTracker.resetForAccountChange()
        activeCategoriesGeneration++
        cachedOwnerKey = currentOwnerKey()
        followingLiveChannelsList.clear()
        followingOfflineChannelsList.clear()
        followingLiveAdapter?.notifyDataSetChanged()
        followingOfflineAdapter?.submitList(emptyList())
        followingCategoriesAdapter?.updateData(emptyList())
        val container = binding.followingScreenContainer
        container.followingSwipeRefresh.isRefreshing = false
        container.followingLiveSection.visibility = View.GONE
        container.followingOfflineSection.visibility = View.GONE
        container.followingCategoriesSection.visibility = View.GONE
        container.followingLoadMoreButton.visibility = View.GONE
        container.followingLoadMoreSpinner.visibility = View.GONE
        applyEmptyStateUi(showEmptyContainer = !prefs.isLoggedIn || prefs.authToken.isNullOrBlank())
        activity.followingDataLoaded = false
    }

    fun refreshForAccountSwitch() {
        clearForAccountChange()
        loadFollowingData()
    }

    fun onChannelFollowed(slug: String, ownerKey: String? = currentOwnerKey()) {
        val currentOwner = syncOwnerOrClear() ?: return
        val mutation = loadTracker.onConfirmedFollow(
            requestOwnerKey = ownerKey,
            currentOwnerKey = currentOwner,
            slug = slug,
            isFollowingScreenActive = isFollowingScreenActive()
        )
        if (!mutation.applied) return

        followingLoadJob?.cancel()
        followingLoadJob = null

        if (mutation.shouldMarkDataStale) {
            activity.followingDataLoaded = false
        }
        if (PreloadCache.getFollowingStreamsForTabForOwner(currentOwner)?.isEmpty() == true) {
            PreloadCache.setFollowingStreamsForTab(null, null)
        }
        applyHasFollowedUpdate(mutation.hasFollowedUpdate)

        if (mutation.shouldReloadFirstPageNow) {
            loadFollowingData(isLoadMore = false, useCache = false)
        } else if (mutation.invalidatedInFlightLoad) {
            resetLoadingUiAfterCancellation()
        }
    }

    fun onChannelUnfollowed(slug: String, ownerKey: String? = currentOwnerKey()) {
        val currentOwner = syncOwnerOrClear() ?: return
        applyConfirmedUnfollowInternal(
            slug = slug,
            requestOwnerKey = ownerKey,
            currentOwnerKey = currentOwner,
            toastUsername = null
        )
    }

    private fun applyConfirmedUnfollowInternal(
        slug: String,
        requestOwnerKey: String?,
        currentOwnerKey: String,
        toastUsername: String?
    ): FollowingUnfollowOutcome? {
        val mutation = loadTracker.onConfirmedUnfollow(
            requestOwnerKey = requestOwnerKey,
            currentOwnerKey = currentOwnerKey,
            slug = slug,
            liveChannels = followingLiveChannelsList,
            offlineChannels = followingOfflineChannelsList,
            isFollowingScreenActive = isFollowingScreenActive()
        )
        val outcome = mutation.unfollowOutcome
        if (!mutation.applied || outcome == null) return null

        followingLoadJob?.cancel()
        followingLoadJob = null

        val removedLocally = outcome.removedLiveIndex != -1 || outcome.removedOfflineIndex != -1
        if (outcome.removedLiveIndex != -1) {
            followingLiveAdapter?.notifyDataSetChanged()
            if (followingLiveChannelsList.isEmpty()) {
                binding.followingScreenContainer.followingLiveSection.visibility = View.GONE
            }
        }
        if (outcome.removedOfflineIndex != -1) {
            followingOfflineAdapter?.submitList(followingOfflineChannelsList.toList())
            if (followingOfflineChannelsList.isEmpty()) {
                binding.followingScreenContainer.followingOfflineSection.visibility = View.GONE
            }
        }
        if (removedLocally && toastUsername != null) {
            AppToast.makeText(
                activity,
                "${activity.getString(R.string.unfollowed)} $toastUsername",
                Toast.LENGTH_SHORT
            ).show()
        }

        applyHasFollowedUpdate(mutation.hasFollowedUpdate)

        if (outcome.confirmedNoFollowedChannels) {
            PreloadCache.setFollowingStreamsForTab(emptyList(), currentOwnerKey)
        } else if (removedLocally && outcome.hasRemainingLocalChannels && loadTracker.lastFetchComplete) {
            PreloadCache.setFollowingStreamsForTab(
                followingLiveChannelsList + followingOfflineChannelsList,
                currentOwnerKey
            )
        } else {
            val targetSlug = FavoriteChannelsPolicy.normalizeSlug(slug)
            PreloadCache.getFollowingStreamsForTabForOwner(currentOwnerKey)?.let { cachedList ->
                val filtered = cachedList.filterNot {
                    FavoriteChannelsPolicy.normalizeSlug(it.slug) == targetSlug
                }
                if (filtered.size != cachedList.size) {
                    if (filtered.isNotEmpty()) {
                        PreloadCache.setFollowingStreamsForTab(filtered, currentOwnerKey)
                    } else {
                        PreloadCache.setFollowingStreamsForTab(null, null)
                    }
                }
            }
        }

        if (mutation.shouldMarkDataStale) {
            activity.followingDataLoaded = false
        }

        if (mutation.shouldReloadFirstPageNow) {
            loadFollowingData(isLoadMore = false, useCache = false)
        } else {
            if (mutation.invalidatedInFlightLoad) {
                resetLoadingUiAfterCancellation()
            }
            if (removedLocally &&
                !outcome.hasRemainingLocalChannels &&
                (activity.followingDataLoaded || toastUsername != null)
            ) {
                applyEmptyStateUi(showEmptyContainer = true)
            }
        }
        return outcome
    }

    fun loadFollowingData(isLoadMore: Boolean = false, useCache: Boolean = true) {
        val requestOwner = syncOwnerOrClear()
        if (loadTracker.isLoading) return

        val requestToken = prefs.authToken
        val container = binding.followingScreenContainer

        if (!prefs.isLoggedIn || requestToken.isNullOrBlank() || requestOwner == null) {
            if (!isLoadMore) {
                loadContinueWatching()
            }
            container.followingSwipeRefresh.isRefreshing = false
            container.followingShimmerLayout.root.visibility = View.GONE
            container.followingLiveSection.visibility = View.GONE
            container.followingOfflineSection.visibility = View.GONE
            container.followingCategoriesSection.visibility = View.GONE
            container.followingLoadMoreButton.visibility = View.GONE
            container.followingLoadMoreSpinner.visibility = View.GONE
            applyEmptyStateUi(showEmptyContainer = true)
            return
        }

        val loadToken = loadTracker.beginLoad(
            ownerKey = requestOwner,
            authToken = requestToken,
            isLoadMore = isLoadMore
        ) ?: return

        if (isLoadMore) {
            container.followingLoadMoreButton.isEnabled = false
            container.followingLoadMoreButton.text = ""
            container.followingLoadMoreSpinner.visibility = View.VISIBLE
        } else {
            // If the home page or splash launcher already fetched following streams for this
            // exact account, show them instantly (no shimmer) and then refresh in the background.
            val cached = if (useCache) {
                PreloadCache.getFollowingStreamsForTabForOwner(requestOwner)
                    ?: PreloadCache.getFollowingStreamsForOwner(requestOwner)?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            if (cached != null) {
                val favorites = prefs.favoriteChannelSlugs
                val liveChannels = FavoriteChannelsPolicy.prioritizeFavorites(
                    cached.filter { it.isLive },
                    favorites
                ) { it.slug }
                val offlineChannels = FavoriteChannelsPolicy.prioritizeFavorites(
                    cached.filter { !it.isLive },
                    favorites
                ) { it.slug }
                followingLiveChannelsList.clear()
                followingOfflineChannelsList.clear()
                followingLiveChannelsList.addAll(liveChannels)
                followingOfflineChannelsList.addAll(offlineChannels)
                // Show the shimmer layout but hide only the channels section so the
                // categories shimmer remains visible while loadFollowedCategories() runs.
                // The channels shimmer (shimmerChannelsSection) is hidden so the cached
                // channel content below it is not blocked.
                container.followingShimmerLayout.root.visibility = View.VISIBLE
                container.followingShimmerLayout.shimmerCategoriesSection.visibility = View.VISIBLE
                container.followingShimmerLayout.shimmerChannelsSection.visibility = View.GONE
                container.followingSwipeRefresh.visibility = View.VISIBLE
                applyEmptyStateUi(showEmptyContainer = false)
                container.followingCategoriesSection.visibility = View.GONE
                if (followingLiveChannelsList.isNotEmpty()) {
                    container.followingLiveSection.visibility = View.VISIBLE
                    setupFollowingLiveAdapter(container.followingLiveRecycler)
                    followingLiveAdapter?.notifyDataSetChanged()
                } else {
                    container.followingLiveSection.visibility = View.GONE
                }
                if (followingOfflineChannelsList.isNotEmpty()) {
                    container.followingOfflineSection.visibility = View.VISIBLE
                    setupFollowingOfflineAdapter(container.followingOfflineRecycler)
                    followingOfflineAdapter?.updateFavorites(prefs.favoriteChannelSlugs)
                    followingOfflineAdapter?.submitList(followingOfflineChannelsList.toList())
                } else {
                    container.followingOfflineSection.visibility = View.GONE
                }
                activity.followingDataLoaded = true
                // Fall through to the network fetch below to silently refresh in background.
            } else {
                container.followingShimmerLayout.root.visibility = View.VISIBLE
                container.followingShimmerLayout.shimmerCategoriesSection.visibility = View.VISIBLE
                container.followingShimmerLayout.shimmerChannelsSection.visibility = View.VISIBLE
                container.followingSwipeRefresh.visibility = View.VISIBLE
                container.followingLiveSection.visibility = View.GONE
                container.followingOfflineSection.visibility = View.GONE
                container.followingCategoriesSection.visibility = View.GONE
                applyEmptyStateUi(showEmptyContainer = false)
            }

            // Load followed categories (only on fresh load/refresh and if logged in)
            if (prefs.isLoggedIn) {
                loadFollowedCategories()
            }
            loadContinueWatching()
        }

        val cursorToFetch = loadTracker.nextCursor
        followingLoadJob?.cancel()
        followingLoadJob = activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val result = repository.getFollowingLiveStreams(requestToken, cursorToFetch)
                val data = result.getOrNull()

                if (data != null) {
                    val allChannels = data.channels
                    val liveChannels = allChannels.filter { it.isLive }
                    val offlineChannels = allChannels.filter { !it.isLive }

                    withContext(Dispatchers.Main) {
                        val decision = loadTracker.evaluateLoadResponse(
                            token = loadToken,
                            currentLoggedIn = prefs.isLoggedIn,
                            currentOwnerKey = currentOwnerKey(),
                            currentAuthToken = prefs.authToken,
                            channels = allChannels,
                            responseNextCursor = data.nextCursor,
                            isCompleteFollowingList = data.isCompleteFollowingList
                        )
                        if (!decision.shouldApply) {
                            return@withContext
                        }
                        loadTracker.finishLoadIfCurrent(loadToken.generation)
                        applyHasFollowedUpdate(decision.hasFollowedUpdate)
                        if (decision.shouldUpdateTabCache) {
                            PreloadCache.setFollowingStreamsForTab(allChannels, requestOwner)
                        }
                        container.followingSwipeRefresh.isRefreshing = false
                        container.followingShimmerLayout.root.visibility = View.GONE
                        container.followingSwipeRefresh.visibility = View.VISIBLE

                        if (!isLoadMore) {
                            followingLiveChannelsList.clear()
                            followingOfflineChannelsList.clear()
                        }

                        val hasMore = decision.nextCursor != null
                        if (allChannels.isEmpty() && followingLiveChannelsList.isEmpty() && followingOfflineChannelsList.isEmpty()) {
                            applyEmptyStateUi(showEmptyContainer = !hasMore)
                            container.followingLiveSection.visibility = View.GONE
                            container.followingOfflineSection.visibility = View.GONE
                            container.followingLoadMoreButton.visibility = if (hasMore) View.VISIBLE else View.GONE
                            container.followingLoadMoreButton.isEnabled = true
                            container.followingLoadMoreButton.setText(R.string.load_more)
                            if (isLoadMore) container.followingLoadMoreSpinner.visibility = View.GONE
                        } else {
                            applyEmptyStateUi(showEmptyContainer = false)

                            // Update Lists (deduplicating across pages by normalized slug) & prioritize favorites
                            val favorites = prefs.favoriteChannelSlugs
                            val existingLiveSlugs = followingLiveChannelsList
                                .map { FavoriteChannelsPolicy.normalizeSlug(it.slug) }
                                .filter { it.isNotEmpty() }
                                .toMutableSet()
                            for (ch in liveChannels) {
                                val normalized = FavoriteChannelsPolicy.normalizeSlug(ch.slug)
                                if (normalized.isEmpty() || existingLiveSlugs.add(normalized)) {
                                    followingLiveChannelsList.add(ch)
                                }
                            }
                            val sortedLive = FavoriteChannelsPolicy.prioritizeFavorites(
                                followingLiveChannelsList,
                                favorites
                            ) { it.slug }
                            followingLiveChannelsList.clear()
                            followingLiveChannelsList.addAll(sortedLive)

                            val existingOfflineSlugs = followingOfflineChannelsList
                                .map { FavoriteChannelsPolicy.normalizeSlug(it.slug) }
                                .filter { it.isNotEmpty() }
                                .toMutableSet()
                            for (ch in offlineChannels) {
                                val normalized = FavoriteChannelsPolicy.normalizeSlug(ch.slug)
                                if (normalized.isEmpty() ||
                                    (normalized !in existingLiveSlugs && existingOfflineSlugs.add(normalized))
                                ) {
                                    followingOfflineChannelsList.add(ch)
                                }
                            }
                            val sortedOffline = FavoriteChannelsPolicy.prioritizeFavorites(
                                followingOfflineChannelsList,
                                favorites
                            ) { it.slug }
                            followingOfflineChannelsList.clear()
                            followingOfflineChannelsList.addAll(sortedOffline)

                            // Live channels section
                            if (followingLiveChannelsList.isNotEmpty()) {
                                if (container.followingLiveSection.visibility != View.VISIBLE) {
                                    container.followingLiveSection.alpha = 0f
                                    container.followingLiveSection.visibility = View.VISIBLE
                                    container.followingLiveSection.animate().alpha(1f).setDuration(400).start()
                                }
                                setupFollowingLiveAdapter(container.followingLiveRecycler)
                                followingLiveAdapter?.notifyDataSetChanged()
                            } else {
                                container.followingLiveSection.visibility = View.GONE
                            }

                            // Offline channels section
                            if (followingOfflineChannelsList.isNotEmpty()) {
                                if (container.followingOfflineSection.visibility != View.VISIBLE) {
                                    container.followingOfflineSection.alpha = 0f
                                    container.followingOfflineSection.visibility = View.VISIBLE
                                    container.followingOfflineSection.animate().alpha(1f).setDuration(400).start()
                                }
                                setupFollowingOfflineAdapter(container.followingOfflineRecycler)
                                followingOfflineAdapter?.updateFavorites(prefs.favoriteChannelSlugs)
                                followingOfflineAdapter?.submitList(followingOfflineChannelsList.toList())
                            } else {
                                container.followingOfflineSection.visibility = View.GONE
                            }

                            // Load more button
                            container.followingLoadMoreButton.visibility = if (hasMore) View.VISIBLE else View.GONE
                            container.followingLoadMoreButton.isEnabled = true
                            container.followingLoadMoreButton.setText(R.string.load_more)
                            if (isLoadMore) container.followingLoadMoreSpinner.visibility = View.GONE
                        }
                        activity.followingDataLoaded = true
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (!loadTracker.isCurrentRequest(
                                token = loadToken,
                                currentLoggedIn = prefs.isLoggedIn,
                                currentOwnerKey = currentOwnerKey(),
                                currentAuthToken = prefs.authToken
                            )
                        ) {
                            return@withContext
                        }
                        loadTracker.finishLoadIfCurrent(loadToken.generation)
                        container.followingSwipeRefresh.isRefreshing = false
                        container.followingShimmerLayout.root.visibility = View.GONE
                        container.followingSwipeRefresh.visibility = View.VISIBLE
                        if (isLoadMore) {
                            container.followingLoadMoreSpinner.visibility = View.GONE
                            container.followingLoadMoreButton.visibility = View.VISIBLE
                            container.followingLoadMoreButton.isEnabled = true
                            container.followingLoadMoreButton.setText(R.string.load_more)
                        }
                        AppToast.makeText(activity, activity.getString(R.string.data_load_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load following data", e)
                withContext(Dispatchers.Main) {
                    if (!loadTracker.isCurrentRequest(
                            token = loadToken,
                            currentLoggedIn = prefs.isLoggedIn,
                            currentOwnerKey = currentOwnerKey(),
                            currentAuthToken = prefs.authToken
                        )
                    ) {
                        return@withContext
                    }
                    loadTracker.finishLoadIfCurrent(loadToken.generation)
                    container.followingSwipeRefresh.isRefreshing = false
                    container.followingShimmerLayout.root.visibility = View.GONE
                    container.followingSwipeRefresh.visibility = View.VISIBLE
                    if (isLoadMore) {
                        container.followingLoadMoreSpinner.visibility = View.GONE
                        container.followingLoadMoreButton.visibility = View.VISIBLE
                        container.followingLoadMoreButton.isEnabled = true
                        container.followingLoadMoreButton.setText(R.string.load_more)
                    }
                }
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    loadTracker.finishLoadIfCurrent(loadToken.generation)
                }
            }
        }
    }

    private fun setupFollowingLiveAdapter(recyclerView: RecyclerView?, @Suppress("UNUSED_PARAMETER") config: android.content.res.Configuration? = null) {
        if (recyclerView == null) return
        
        // Responsive Layout based on available width
        val displayMetrics = activity.resources.displayMetrics
        val screenWidthDp = displayMetrics.widthPixels / displayMetrics.density
        
        val spanCount = when {
            screenWidthDp >= 840 -> 3 // Landscape Tablet / Desktop
            screenWidthDp >= 580 -> 2 // Portrait Tablet / Large Phone Landscape
            else -> 1 // Phone Portrait / Small Window
        }

        if (recyclerView.layoutManager == null || (recyclerView.layoutManager is androidx.recyclerview.widget.GridLayoutManager && (recyclerView.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount != spanCount) || (spanCount > 1 && recyclerView.layoutManager !is androidx.recyclerview.widget.GridLayoutManager)) {
            if (spanCount > 1) {
                recyclerView.layoutManager = androidx.recyclerview.widget.GridLayoutManager(activity, spanCount).apply {
                    isItemPrefetchEnabled = true
                    initialPrefetchItemCount = spanCount * 2
                }
            } else {
                recyclerView.layoutManager = LinearLayoutManager(activity).apply {
                    isItemPrefetchEnabled = true
                    initialPrefetchItemCount = 4
                }
            }
        }
        
        recyclerView.setItemViewCacheSize(10)
        recyclerView.setHasFixedSize(true)
        
        if (followingLiveAdapter == null) {
            followingLiveAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            
                inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                    val thumbnail: ImageView = view.findViewById(R.id.channelThumbnail)
                    val profilePic: ImageView = view.findViewById(R.id.channelProfilePic)
                    val username: TextView = view.findViewById(R.id.channelUsername)
                    val favoriteStar: ImageView? = view.findViewById(R.id.channelFavoriteStar)
                    val category: TextView = view.findViewById(R.id.channelCategory)
                    val streamerName: TextView = view.findViewById(R.id.channelStreamerName)
                    val viewerCount: TextView = view.findViewById(R.id.viewerCount)
                    val tagsContainer: LinearLayout? = view.findViewById(R.id.tagsContainer)
                }
                
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val view = activity.layoutInflater.inflate(R.layout.item_following_channel_card, parent, false)
                    // adjust margins for grid vs list
                    val horizontalMargin = if (spanCount > 1) 8.dpToPx(activity.resources) else 0
                    
                    view.layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = 16.dpToPx(activity.resources)
                        leftMargin = horizontalMargin
                        rightMargin = horizontalMargin
                    }
                    return ViewHolder(view)
                }
                
                override fun getItemCount(): Int = followingLiveChannelsList.size
                
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    if (holder !is ViewHolder) return
                    val channel = followingLiveChannelsList[position]
                    val rowPalette = ThemeEngine.resolve(activity, prefs)
                    ThemeEngine.applyToViewTree(holder.itemView, rowPalette)
                    
                    var thumbnailUrl = channel.thumbnailUrl
                    
                    val profileUrl = channel.getEffectiveProfilePicUrl()

                    val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
                    val thumbToLoad = thumbnailUrl ?: defaultThumb
                    
                    // Only reload if URL changed
                    if (holder.thumbnail.tag != thumbToLoad) {
                        holder.thumbnail.tag = thumbToLoad
                        val factory = com.bumptech.glide.request.transition.DrawableCrossFadeFactory.Builder().setCrossFadeEnabled(true).build()
                        Glide.with(activity)
                            .load(thumbToLoad)
                            .override(640, 360)
                            .signature(ThumbnailCacheHelper.getCacheSignature())
                            .placeholder(ShimmerDrawable(isCircle = false))
                            .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(factory))
                            .error(
                                Glide.with(activity)
                                    .load(defaultThumb)
                                    .override(240, 135)
                                    .transform(BlurTransformation(25, 3))
                            )
                            .into(holder.thumbnail)
                    }
                    
                    // Only reload if URL changed
                    if (holder.profilePic.tag != profileUrl) {
                        holder.profilePic.tag = profileUrl
                        Glide.with(activity)
                            .load(profileUrl)
                            .circleCrop()
                            .placeholder(R.drawable.default_avatar)
                            .into(holder.profilePic)
                    }
                    
                    holder.username.text = channel.username
                    holder.favoriteStar?.visibility =
                        if (FavoriteChannelsPolicy.isFavorite(prefs.favoriteChannelSlugs, channel.slug)) {
                            View.VISIBLE
                        } else {
                            View.GONE
                        }
                    val localizedCategory = CategoryUtils.getLocalizedCategoryName(
                        holder.category.context,
                        channel.categoryName,
                        channel.categorySlug
                    )
                    holder.category.text = localizedCategory
                    holder.streamerName.text = channel.title
                    
                    val viewers = channel.viewerCount
                    holder.viewerCount.text = activity.getString(R.string.watching_count_label, activity.formatViewerCount(viewers.toLong()))
                    
                    holder.tagsContainer?.let { container ->
                        container.removeAllViews()
                        
                        channel.language?.let { lang ->
                            val displayText = activity.getLanguageName(lang)
                            val tagView = activity.layoutInflater.inflate(R.layout.item_tag, container, false) as TextView
                            tagView.text = displayText.uppercase()
                            ThemeEngine.applyToView(tagView, rowPalette)
                            container.addView(tagView)
                        }
                        
                        if (channel.isMature) {
                            val tagView = activity.layoutInflater.inflate(R.layout.item_tag, container, false) as TextView
                            tagView.text = activity.getString(R.string.rating_18_plus)
                            ThemeEngine.applyToView(tagView, rowPalette)
                            tagView.setTextColor(Color.parseColor("#FF5252"))
                            container.addView(tagView)
                        }
                        
                        channel.tags?.take(3)?.forEach { tag ->
                            val tagView = activity.layoutInflater.inflate(R.layout.item_tag, container, false) as TextView
                            tagView.text = tag
                            ThemeEngine.applyToView(tagView, rowPalette)
                            container.addView(tagView)
                        }
                    }
                    
                    holder.itemView.setOnClickListener {
                        activity.openChannel(channel)
                    }
                    
                    // Profile pic click opens channel profile
                    holder.profilePic.setOnClickListener {
                        activity.channelProfileManager.openChannelProfile(channel.slug)
                    }
                }
            }
        }
        
        if (recyclerView.adapter == null) {
             recyclerView.adapter = followingLiveAdapter
        }
    }

    private fun setupFollowingOfflineAdapter(recyclerView: RecyclerView?, @Suppress("UNUSED_PARAMETER") config: android.content.res.Configuration? = null) {
        if (recyclerView == null) return
        
        // Responsive Layout based on available width
        val displayMetrics = activity.resources.displayMetrics
        val screenWidthDp = displayMetrics.widthPixels / displayMetrics.density
        
        val spanCount = when {
            screenWidthDp >= 840 -> 3 // Landscape Tablet / Desktop
            screenWidthDp >= 580 -> 2 // Portrait Tablet / Large Phone Landscape
            else -> 1 // Phone Portrait / Small Window
        }

        if (recyclerView.layoutManager == null || (recyclerView.layoutManager is androidx.recyclerview.widget.GridLayoutManager && (recyclerView.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount != spanCount) || (spanCount > 1 && recyclerView.layoutManager !is androidx.recyclerview.widget.GridLayoutManager)) {
            if (spanCount > 1) {
                recyclerView.layoutManager = androidx.recyclerview.widget.GridLayoutManager(activity, spanCount)
            } else {
                recyclerView.layoutManager = LinearLayoutManager(activity).apply {
                    isItemPrefetchEnabled = false
                }
            }
        }
        
        recyclerView.setItemViewCacheSize(2)
        recyclerView.setHasFixedSize(true)
        
        if (followingOfflineAdapter == null) {
            followingOfflineAdapter = dev.xacnio.kciktv.shared.ui.adapter.OfflineChannelAdapter(
                onChannelClick = { channel ->
                    activity.openChannel(channel)
                },
                onProfileClick = { channel ->
                    activity.channelProfileManager.openChannelProfile(channel.slug)
                },
                onUnfollowClick = { channel ->
                    showUnfollowDialog(channel)
                },
                themeColor = ThemeEngine.resolve(activity, prefs).accent
            ).apply {
                updateFavorites(prefs.favoriteChannelSlugs)
            }
        }
        
        if (recyclerView.adapter == null) {
             recyclerView.adapter = followingOfflineAdapter
        }
    }

    fun loadFollowedCategories() {
        val container = binding.followingScreenContainer
        val requestOwner = currentOwnerKey() ?: return
        val requestToken = prefs.authToken ?: return
        val requestGen = ++activeCategoriesGeneration

        followedCategoriesJob?.cancel()
        followedCategoriesJob = activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val result = repository.getFollowedCategories(requestToken)
                val categories = result.getOrNull()
                
                withContext(Dispatchers.Main) {
                    if (requestGen != activeCategoriesGeneration ||
                        requestOwner != currentOwnerKey() ||
                        requestToken != prefs.authToken
                    ) {
                        return@withContext
                    }
                    // Hide categories shimmer when categories load (regardless of result)
                    container.followingShimmerLayout.shimmerCategoriesSection.visibility = View.GONE
                    
                    if (categories != null && categories.isNotEmpty()) {
                        if (container.followingCategoriesSection.visibility != View.VISIBLE) {
                            container.followingCategoriesSection.alpha = 0f
                            container.followingCategoriesSection.visibility = View.VISIBLE
                            container.followingCategoriesSection.animate().alpha(1f).setDuration(400).start()
                        }
                        setupFollowingCategoriesAdapter(container.followingCategoriesRecycler, categories)
                    } else {
                        container.followingCategoriesSection.visibility = View.GONE
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load followed categories", e)
                withContext(Dispatchers.Main) {
                    if (requestGen != activeCategoriesGeneration ||
                        requestOwner != currentOwnerKey() ||
                        requestToken != prefs.authToken
                    ) {
                        return@withContext
                    }
                    // Hide categories shimmer even on error
                    container.followingShimmerLayout.shimmerCategoriesSection.visibility = View.GONE
                    container.followingCategoriesSection.visibility = View.GONE
                }
            }
        }
    }

    private fun setupFollowingCategoriesAdapter(recyclerView: RecyclerView?, categories: List<dev.xacnio.kciktv.shared.data.model.TopCategory>) {
        if (recyclerView == null) return
        
        // Add SnapHelper just like Home screen
        if (recyclerView.onFlingListener == null) {
            androidx.recyclerview.widget.LinearSnapHelper().attachToRecyclerView(recyclerView)
        }
        
        if (followingCategoriesAdapter == null) {
            followingCategoriesAdapter = dev.xacnio.kciktv.shared.ui.adapter.FollowingCategoriesAdapter(categories) { category ->
                // Open Category Details
                // Assuming BrowseManager handles opening category details. 
                // We need to access it via activity.browseManager (if available) or similar.
                // MobilePlayerActivity should have browseManager public.
                try {
                    activity.browseManager.openCategoryDetails(category)
                } catch (e: Exception) {
                     Log.e(TAG, "Error opening category details: ${e.message}")
                }
            }
            recyclerView.adapter = followingCategoriesAdapter
        } else {
            followingCategoriesAdapter?.updateData(categories)
        }
    }

    private var continueWatchingList = mutableListOf<dev.xacnio.kciktv.shared.data.prefs.AppPreferences.VodWatchState>()
    private var continueWatchingAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>? = null

    fun loadContinueWatching() {
        val history = prefs.getVodWatchHistory()
        continueWatchingList.clear()
        continueWatchingList.addAll(history)
        
        val container = binding.followingScreenContainer
        
        container.followingHistoryClearButton.setOnClickListener {
            prefs.clearVodWatchHistory()
            continueWatchingList.clear()
            continueWatchingAdapter?.notifyDataSetChanged()
            container.followingContinueWatchingSection.visibility = View.GONE
        }
        
        if (continueWatchingList.isNotEmpty()) {
            container.followingContinueWatchingSection.visibility = View.VISIBLE
            setupContinueWatchingAdapter(container.followingContinueWatchingRecycler)
            continueWatchingAdapter?.notifyDataSetChanged()
        } else {
            container.followingContinueWatchingSection.visibility = View.GONE
        }
    }

    private fun setupContinueWatchingAdapter(recyclerView: RecyclerView?) {
        if (recyclerView == null) return
        
        if (recyclerView.layoutManager == null) {
            recyclerView.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        }
        
        if (continueWatchingAdapter == null) {
            continueWatchingAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                
                inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                    val thumbnail: ImageView = view.findViewById(R.id.videoThumbnail)
                    val durationBadge: TextView = view.findViewById(R.id.videoDuration)
                    val progressBar: android.widget.ProgressBar = view.findViewById(R.id.watchProgressBar)
                    val profilePic: ImageView = view.findViewById(R.id.channelProfilePic)
                    val title: TextView = view.findViewById(R.id.videoTitle)
                    val channelName: TextView = view.findViewById(R.id.channelName)
                    val removeButton: ImageView = view.findViewById(R.id.removeButton)
                }

                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val view = activity.layoutInflater.inflate(R.layout.item_continue_watching, parent, false)
                    return ViewHolder(view)
                }

                override fun getItemCount(): Int = continueWatchingList.size

                private fun removeItemFromUi(holder: ViewHolder, videoId: String) {
                    if (videoId.isNotBlank()) {
                        prefs.removeVodProgress(videoId)
                    }
                    val currentPos = holder.adapterPosition
                    if (currentPos != RecyclerView.NO_POSITION && currentPos < continueWatchingList.size) {
                        continueWatchingList.removeAt(currentPos)
                        notifyItemRemoved(currentPos)

                        if (continueWatchingList.isEmpty()) {
                            activity.binding.followingScreenContainer.followingContinueWatchingSection.visibility = View.GONE
                        }
                    }
                }

                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    if (holder !is ViewHolder) return
                    val state = continueWatchingList[position]
                    
                    val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
                    Glide.with(activity)
                        .load(state.thumbnailUrl ?: defaultThumb)
                        .placeholder(ShimmerDrawable(isCircle = false))
                        .error(Glide.with(activity).load(defaultThumb))
                        .into(holder.thumbnail)
                        
                    Glide.with(activity)
                        .load(state.profilePic)
                        .circleCrop()
                        .placeholder(R.drawable.ic_user)
                        .into(holder.profilePic)
                        
                    holder.title.text = state.videoTitle
                    holder.channelName.text = state.channelName
                    
                    if (state.duration > 0) {
                        val progress = ((state.watchedDuration.toFloat() / state.duration) * 1000).toInt()
                        holder.progressBar.progress = progress
                        holder.progressBar.max = 1000
                        
                        // Remaining time or total duration?
                        // Format: 10:00 (Total) or Remaining? Usually total duration on badge.
                        holder.durationBadge.text = formatDuration(state.duration)
                        holder.durationBadge.visibility = View.VISIBLE
                    } else {
                        holder.progressBar.progress = 0
                        holder.durationBadge.visibility = View.GONE
                    }
                    
                    holder.itemView.setOnClickListener {
                        val videoId = state.videoId
                        if (videoId.isBlank() || (state.sourceUrl.isNullOrBlank() && state.channelSlug.isNullOrBlank() && state.channelId.isNullOrBlank())) {
                            removeItemFromUi(holder, videoId)
                            return@setOnClickListener
                        }

                        // Play Video
                        // We need to create a ChannelVideo object and ChannelItem
                        // State has most info.
                        
                        val channel = ChannelItem(
                            id = state.channelId ?: "",
                            slug = state.channelSlug ?: "",
                            username = state.channelName ?: "",
                            title = null,
                            viewerCount = 0,
                            thumbnailUrl = null,
                            profilePicUrl = state.profilePic,
                            playbackUrl = null,
                            categoryName = state.categoryName,
                            categorySlug = state.categorySlug,
                            language = null
                        )
                        
                        val video = dev.xacnio.kciktv.shared.data.model.ChannelVideo(
                            topId = videoId.toLongOrNull(),
                            topLiveStreamId = null,
                            uuid = videoId,
                            createdAt = null,
                            updatedAt = null,
                            topSessionTitle = state.videoTitle,
                            topDuration = state.duration,
                            topViewerCount = 0,
                            views = 0,
                            topLanguage = null,
                            topIsMature = null,
                            topCategories = if (state.categoryName != null && state.categorySlug != null) {
                                listOf(
                                    dev.xacnio.kciktv.shared.data.model.TopCategory(
                                        id = 0L,
                                        categoryId = 0L,
                                        name = state.categoryName,
                                        slug = state.categorySlug,
                                        tags = null,
                                        description = null,
                                        viewers = 0,
                                        followersCount = 0,
                                        banner = null,
                                        parentCategory = null
                                    )
                                )
                            } else null,
                            topThumbnail = if (state.thumbnailUrl != null) dev.xacnio.kciktv.shared.data.model.VideoThumbnail(state.thumbnailUrl, null) else null,
                            topThumb = state.thumbnailUrl,
                            topIsLive = false,
                            source = state.sourceUrl?.takeIf { it.isNotBlank() },
                            livestream = null
                        )
                        
                        // playVideo expects ChannelVideo and ChannelData
                        activity.playVideo(video, channel, state.watchedDuration)
                    }

                    holder.profilePic.setOnClickListener {
                        state.channelSlug?.let { slug ->
                            if (slug.isNotEmpty()) {
                                activity.channelProfileManager.openChannelProfile(slug)
                            }
                        }
                    }

                    holder.removeButton.setOnClickListener {
                        removeItemFromUi(holder, state.videoId)
                    }
                }
            }
            recyclerView.adapter = continueWatchingAdapter
        }
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    fun updateVideoProgress(videoId: String, watchedDuration: Long, totalDuration: Long) {
        val index = continueWatchingList.indexOfFirst { it.videoId == videoId }
        if (index != -1) {
            val item = continueWatchingList[index]
            // Update item in list
            // VodWatchState is a data class, so we copy it
            continueWatchingList[index] = item.copy(watchedDuration = watchedDuration, duration = totalDuration)
            
            // Notify only that item changed
            // Using payload to avoid flickering if possible, or just standard notify
            continueWatchingAdapter?.notifyItemChanged(index)
        } else {
            // New video not in list yet? Reload fully to be safe and insert it correctly
            loadContinueWatching()
        }
    }

    fun updateLayout(config: android.content.res.Configuration? = null) {
        if (binding.followingScreenContainer.root.visibility == View.VISIBLE) {
            setupFollowingLiveAdapter(binding.followingScreenContainer.followingLiveRecycler, config)
            setupFollowingOfflineAdapter(binding.followingScreenContainer.followingOfflineRecycler, config)
        }
    }

    fun refreshFavoriteOrdering() {
        val favorites = prefs.favoriteChannelSlugs
        if (followingLiveChannelsList.isNotEmpty()) {
            val sortedLive = FavoriteChannelsPolicy.prioritizeFavorites(
                followingLiveChannelsList,
                favorites
            ) { it.slug }
            followingLiveChannelsList.clear()
            followingLiveChannelsList.addAll(sortedLive)
            followingLiveAdapter?.notifyDataSetChanged()
        }
        followingOfflineAdapter?.updateFavorites(favorites)
        if (followingOfflineChannelsList.isNotEmpty()) {
            val sortedOffline = FavoriteChannelsPolicy.prioritizeFavorites(
                followingOfflineChannelsList,
                favorites
            ) { it.slug }
            followingOfflineChannelsList.clear()
            followingOfflineChannelsList.addAll(sortedOffline)
            followingOfflineAdapter?.submitList(followingOfflineChannelsList.toList())
        }
    }

    private fun showUnfollowDialog(channel: ChannelItem) {
        val title = activity.getString(R.string.unfollow_confirm_title, channel.username)
        
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(activity.getString(R.string.unfollow_confirm_title, channel.username))
            .setPositiveButton(activity.getString(R.string.unfollow)) { _, _ ->
                performUnfollow(channel)
            }
            .setNegativeButton(activity.getString(R.string.cancel), null)
            .create()
        ThemeEngine.styleAlertDialog(dialog, ThemeEngine.resolve(activity, prefs)).show()
    }

    private fun performUnfollow(channel: ChannelItem) {
        val requestOwner = currentOwnerKey() ?: return
        val requestToken = prefs.authToken ?: return
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val result = repository.unfollowChannel(channel.slug, requestToken)
            
            withContext(Dispatchers.Main) {
                if (requestOwner != currentOwnerKey() || requestToken != prefs.authToken) {
                    return@withContext
                }
                if (result.isSuccess) {
                    val currentOwner = syncOwnerOrClear() ?: return@withContext
                    if (requestOwner != currentOwner) return@withContext
                    if (FavoriteChannelsPolicy.isFavorite(prefs.favoriteChannelSlugs, channel.slug)) {
                        prefs.favoriteChannelSlugs = FavoriteChannelsPolicy.toggleFavorite(
                            prefs.favoriteChannelSlugs,
                            channel.slug
                        )
                    }
                    followingOfflineAdapter?.updateFavorites(prefs.favoriteChannelSlugs)

                    applyConfirmedUnfollowInternal(
                        slug = channel.slug,
                        requestOwnerKey = requestOwner,
                        currentOwnerKey = currentOwner,
                        toastUsername = channel.username
                    )
                    activity.channelProfileManager.updateChannelProfileFollowButton(
                        isFollowing = false,
                        channelSlug = channel.slug,
                        ownerKey = requestOwner
                    )
                } else {
                    AppToast.makeText(activity, activity.getString(R.string.operation_failed, result.exceptionOrNull()?.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

internal enum class FollowingEmptyStateMode {
    LOGIN_REQUIRED,
    NO_FOLLOWED_CHANNELS
}

internal data class FollowingEmptyStateUi(
    val showEmptyContainer: Boolean,
    val mode: FollowingEmptyStateMode,
    val showLoginButton: Boolean
)

internal fun resolveFollowingEmptyStateUi(
    isLoggedIn: Boolean,
    showEmptyContainer: Boolean
): FollowingEmptyStateUi {
    return if (!isLoggedIn) {
        FollowingEmptyStateUi(
            showEmptyContainer = showEmptyContainer,
            mode = FollowingEmptyStateMode.LOGIN_REQUIRED,
            showLoginButton = true
        )
    } else {
        FollowingEmptyStateUi(
            showEmptyContainer = showEmptyContainer,
            mode = FollowingEmptyStateMode.NO_FOLLOWED_CHANNELS,
            showLoginButton = false
        )
    }
}

internal data class FollowingUnfollowOutcome(
    val removedLiveIndex: Int,
    val removedOfflineIndex: Int,
    val hasRemainingLocalChannels: Boolean,
    val confirmedNoFollowedChannels: Boolean
)

internal fun applyConfirmedChannelUnfollow(
    requestOwnerKey: String?,
    currentOwnerKey: String?,
    slug: String,
    liveChannels: MutableList<ChannelItem>,
    offlineChannels: MutableList<ChannelItem>,
    nextCursor: String?,
    lastFetchComplete: Boolean
): FollowingUnfollowOutcome? {
    if (requestOwnerKey.isNullOrBlank() ||
        currentOwnerKey.isNullOrBlank() ||
        requestOwnerKey != currentOwnerKey
    ) {
        return null
    }
    val targetSlug = FavoriteChannelsPolicy.normalizeSlug(slug)
    if (targetSlug.isEmpty()) return null

    val liveIndex = liveChannels.indexOfFirst {
        FavoriteChannelsPolicy.normalizeSlug(it.slug) == targetSlug
    }
    if (liveIndex != -1) {
        liveChannels.removeAt(liveIndex)
    }

    val offlineIndex = offlineChannels.indexOfFirst {
        FavoriteChannelsPolicy.normalizeSlug(it.slug) == targetSlug
    }
    if (offlineIndex != -1) {
        offlineChannels.removeAt(offlineIndex)
    }

    val hasRemaining = liveChannels.isNotEmpty() || offlineChannels.isNotEmpty()
    val confirmedEmpty = !hasRemaining && nextCursor == null && lastFetchComplete
    return FollowingUnfollowOutcome(
        removedLiveIndex = liveIndex,
        removedOfflineIndex = offlineIndex,
        hasRemainingLocalChannels = hasRemaining,
        confirmedNoFollowedChannels = confirmedEmpty
    )
}

internal enum class FollowingHasFollowedUpdate {
    UNCHANGED,
    SET_TRUE,
    SET_FALSE
}

internal data class FollowingLoadStartToken(
    val generation: Long,
    val ownerKey: String,
    val authToken: String,
    val isLoadMore: Boolean
)

internal data class FollowingLoadResponseDecision(
    val shouldApply: Boolean,
    val nextCursor: String? = null,
    val nextLastFetchComplete: Boolean = false,
    val hasFollowedUpdate: FollowingHasFollowedUpdate = FollowingHasFollowedUpdate.UNCHANGED,
    val shouldUpdateTabCache: Boolean = false
) {
    companion object {
        fun ignoreStale(): FollowingLoadResponseDecision =
            FollowingLoadResponseDecision(shouldApply = false)
    }
}

internal data class FollowingMutationResult(
    val applied: Boolean,
    val invalidatedInFlightLoad: Boolean = false,
    val shouldReloadFirstPageNow: Boolean = false,
    val shouldMarkDataStale: Boolean = false,
    val hasFollowedUpdate: FollowingHasFollowedUpdate = FollowingHasFollowedUpdate.UNCHANGED,
    val unfollowOutcome: FollowingUnfollowOutcome? = null
)

internal class FollowingListLoadTracker {
    var activeLoadGeneration: Long = 0L
        private set
    var isLoading: Boolean = false
        private set
    var nextCursor: String? = null
    var lastFetchComplete: Boolean = false
        private set

    fun beginLoad(
        ownerKey: String?,
        authToken: String?,
        isLoadMore: Boolean
    ): FollowingLoadStartToken? {
        if (isLoading) return null
        if (ownerKey.isNullOrBlank() || authToken.isNullOrBlank()) return null
        isLoading = true
        val gen = ++activeLoadGeneration
        if (!isLoadMore) {
            nextCursor = null
            lastFetchComplete = false
        }
        return FollowingLoadStartToken(
            generation = gen,
            ownerKey = ownerKey,
            authToken = authToken,
            isLoadMore = isLoadMore
        )
    }

    fun isCurrentRequest(
        token: FollowingLoadStartToken,
        currentLoggedIn: Boolean,
        currentOwnerKey: String?,
        currentAuthToken: String?
    ): Boolean {
        return token.generation == activeLoadGeneration &&
            currentLoggedIn &&
            !currentOwnerKey.isNullOrBlank() &&
            token.ownerKey == currentOwnerKey &&
            !currentAuthToken.isNullOrBlank() &&
            token.authToken == currentAuthToken
    }

    fun finishLoadIfCurrent(generation: Long) {
        if (generation == activeLoadGeneration) {
            isLoading = false
        }
    }

    fun resetForAccountChange(): Boolean {
        val hadInFlight = isLoading
        activeLoadGeneration++
        isLoading = false
        nextCursor = null
        lastFetchComplete = false
        return hadInFlight
    }

    fun invalidateInFlightLoad(): Boolean {
        val hadInFlight = isLoading
        activeLoadGeneration++
        isLoading = false
        return hadInFlight
    }

    fun evaluateLoadResponse(
        token: FollowingLoadStartToken,
        currentLoggedIn: Boolean,
        currentOwnerKey: String?,
        currentAuthToken: String?,
        channels: List<ChannelItem>,
        responseNextCursor: String?,
        isCompleteFollowingList: Boolean
    ): FollowingLoadResponseDecision {
        if (!isCurrentRequest(token, currentLoggedIn, currentOwnerKey, currentAuthToken)) {
            return FollowingLoadResponseDecision.ignoreStale()
        }

        val updatedComplete = if (!token.isLoadMore) {
            isCompleteFollowingList
        } else {
            lastFetchComplete && isCompleteFollowingList
        }
        nextCursor = responseNextCursor
        lastFetchComplete = updatedComplete

        val hasFollowedUpdate = when {
            channels.isNotEmpty() -> FollowingHasFollowedUpdate.SET_TRUE
            !token.isLoadMore && isCompleteFollowingList && responseNextCursor == null ->
                FollowingHasFollowedUpdate.SET_FALSE
            else -> FollowingHasFollowedUpdate.UNCHANGED
        }

        val shouldUpdateTabCache = !token.isLoadMore &&
            isCompleteFollowingList &&
            (channels.isNotEmpty() || responseNextCursor == null)

        return FollowingLoadResponseDecision(
            shouldApply = true,
            nextCursor = responseNextCursor,
            nextLastFetchComplete = updatedComplete,
            hasFollowedUpdate = hasFollowedUpdate,
            shouldUpdateTabCache = shouldUpdateTabCache
        )
    }

    fun onConfirmedFollow(
        requestOwnerKey: String?,
        currentOwnerKey: String?,
        slug: String,
        isFollowingScreenActive: Boolean
    ): FollowingMutationResult {
        if (requestOwnerKey.isNullOrBlank() ||
            currentOwnerKey.isNullOrBlank() ||
            requestOwnerKey != currentOwnerKey
        ) {
            return FollowingMutationResult(applied = false)
        }
        val targetSlug = FavoriteChannelsPolicy.normalizeSlug(slug)
        if (targetSlug.isEmpty()) {
            return FollowingMutationResult(applied = false)
        }

        val hadInFlight = invalidateInFlightLoad()
        nextCursor = null
        lastFetchComplete = false

        return FollowingMutationResult(
            applied = true,
            invalidatedInFlightLoad = hadInFlight,
            shouldReloadFirstPageNow = isFollowingScreenActive,
            shouldMarkDataStale = true,
            hasFollowedUpdate = FollowingHasFollowedUpdate.SET_TRUE
        )
    }

    fun onConfirmedUnfollow(
        requestOwnerKey: String?,
        currentOwnerKey: String?,
        slug: String,
        liveChannels: MutableList<ChannelItem>,
        offlineChannels: MutableList<ChannelItem>,
        isFollowingScreenActive: Boolean
    ): FollowingMutationResult {
        val outcome = applyConfirmedChannelUnfollow(
            requestOwnerKey = requestOwnerKey,
            currentOwnerKey = currentOwnerKey,
            slug = slug,
            liveChannels = liveChannels,
            offlineChannels = offlineChannels,
            nextCursor = nextCursor,
            lastFetchComplete = lastFetchComplete
        ) ?: return FollowingMutationResult(applied = false)

        val hadInFlight = invalidateInFlightLoad()
        val removedLocally = outcome.removedLiveIndex != -1 || outcome.removedOfflineIndex != -1
        val needsFreshFetch = hadInFlight ||
            (!outcome.hasRemainingLocalChannels && !outcome.confirmedNoFollowedChannels) ||
            (!removedLocally && !outcome.confirmedNoFollowedChannels)

        if (needsFreshFetch) {
            nextCursor = null
            lastFetchComplete = false
        }

        val hasFollowedUpdate = when {
            outcome.confirmedNoFollowedChannels -> FollowingHasFollowedUpdate.SET_FALSE
            removedLocally && outcome.hasRemainingLocalChannels -> FollowingHasFollowedUpdate.SET_TRUE
            else -> FollowingHasFollowedUpdate.UNCHANGED
        }

        return FollowingMutationResult(
            applied = true,
            invalidatedInFlightLoad = hadInFlight,
            shouldReloadFirstPageNow = needsFreshFetch && isFollowingScreenActive,
            shouldMarkDataStale = needsFreshFetch,
            hasFollowedUpdate = hasFollowedUpdate,
            unfollowOutcome = outcome
        )
    }
}

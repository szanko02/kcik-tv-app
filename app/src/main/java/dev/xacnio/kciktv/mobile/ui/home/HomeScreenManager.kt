/**
 * File: HomeScreenManager.kt
 *
 * Description: Manages business logic, state, and UI interactions for Home Screen.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.home

import android.graphics.Color
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.shared.util.Constants
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.TopCategory
import dev.xacnio.kciktv.shared.data.model.BrowseClip
import dev.xacnio.kciktv.shared.data.model.ClipPlayDetails
import dev.xacnio.kciktv.shared.data.model.ClipChannel
import dev.xacnio.kciktv.shared.data.model.ClipCategory
import dev.xacnio.kciktv.shared.data.model.ClipCreator
import dev.xacnio.kciktv.shared.util.ShimmerDrawable
import dev.xacnio.kciktv.shared.util.CategoryUtils
import dev.xacnio.kciktv.shared.util.ThumbnailCacheHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.mobile.ui.home.featured.FeaturedHeroController
import dev.xacnio.kciktv.shared.ui.adapter.LiveStoryAdapter
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

/**
 * Manages Home Screen data loading, adapters, and dynamic sections.
 */
class HomeScreenManager(private val activity: MobilePlayerActivity) {

    private val binding get() = activity.binding
    private val prefs get() = activity.prefs
    private val repository get() = activity.repository
    private val TAG = "HomeScreenManager"

    private var featuredHero: FeaturedHeroController? = null
    // Desired hero thumbnail state. Tracked separately so it survives the hero being created
    // lazily after a channel is already playing (startup quick-play), where the earlier
    // featuredHero?.enterThumbnailMode() call was a no-op on the still-null controller.
    private var heroThumbnailDesired = false
    private var isHomeVisible = false
    private var isHeroScrollVisible = true
    private var scrollListenerAttached = false
    private var homeLoadJob: Job? = null
    private var activeHomeLoadGeneration = 0L

    private fun currentOwnerKey(): String? =
        if (prefs.isLoggedIn && !prefs.authToken.isNullOrBlank()) {
            PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
        } else {
            null
        }

    private fun clearLiveStoriesRowUi() {
        val recycler = binding.homeScreenContainer.homeLiveStoriesRecycler
        (recycler.adapter as? LiveStoryAdapter)?.submitList(emptyList())
        recycler.adapter = null
        binding.homeScreenContainer.homeLiveStoriesSection.visibility = View.GONE
    }

    private fun clearFollowingChannelsRowUi() {
        val recycler = binding.homeScreenContainer.homeFollowingRecycler
        recycler.adapter = null
        binding.homeScreenContainer.homeFollowingSection.visibility = View.GONE
    }

    private fun clearFollowingRowsUi() {
        clearLiveStoriesRowUi()
        clearFollowingChannelsRowUi()
    }

    fun clearForAccountChange() {
        homeLoadJob?.cancel()
        homeLoadJob = null
        activeHomeLoadGeneration++
        clearFollowingRowsUi()
        binding.homeScreenContainer.homeSwipeRefresh.isRefreshing = false
        val shimmerFollowingSection = binding.homeScreenContainer.homeShimmerLayout.root
            .findViewById<View>(R.id.shimmerFollowingSection)
        if (shimmerFollowingSection != null) {
            shimmerFollowingSection.visibility = if (prefs.isLoggedIn) View.VISIBLE else View.GONE
        }
        activity.homeDataLoaded = false
    }

    fun loadHomeScreenData() {
        homeLoadJob?.cancel()
        homeLoadJob = null
        val requestGen = ++activeHomeLoadGeneration
        val requestLoggedIn = prefs.isLoggedIn
        val requestToken = if (requestLoggedIn) prefs.authToken?.takeIf { it.isNotBlank() } else null
        val requestOwnerKey = if (requestLoggedIn && requestToken != null) {
            PreloadCache.accountOwnerKey(prefs.userId, prefs.username, requestToken)
        } else {
            null
        }

        val isSwipeRefreshing = binding.homeScreenContainer.homeSwipeRefresh.isRefreshing
        val preloadedFollowing = requestOwnerKey?.let { PreloadCache.getFollowingStreamsForOwner(it) }
        
        // Unified check for preloaded data
        val hasPreloadedData = PreloadCache.categories != null && 
                               PreloadCache.featuredStreams != null && 
                               (!requestLoggedIn || preloadedFollowing != null)
        
        Log.d("Preload", "HomeScreen - Check: hasPreloaded=$hasPreloadedData (Cats=${PreloadCache.categories != null}, Featured=${PreloadCache.featuredStreams != null}, Following=${preloadedFollowing != null})")

        if (!requestLoggedIn || requestToken == null || requestOwnerKey == null) {
            clearFollowingRowsUi()
        }

        // Priority 1: If we have preloaded data, hide ALL loading indicators IMMEDIATELY
        if (hasPreloadedData) {
            binding.homeScreenContainer.homeSwipeRefresh.visibility = View.VISIBLE
            binding.homeScreenContainer.homeShimmerLayout.root.visibility = View.GONE
            binding.homeScreenContainer.homeCategoriesSection.visibility = View.VISIBLE
        } 
        // Priority 2: If we are NOT pull-to-refreshing and have NO data, show shimmer/loading
        else if (!isSwipeRefreshing) {
            binding.homeScreenContainer.homeShimmerLayout.root.visibility = View.VISIBLE
            binding.homeScreenContainer.homeSwipeRefresh.visibility = View.GONE

            // Hide following shimmer if not logged in
            val shimmerFollowingSection = binding.homeScreenContainer.homeShimmerLayout.root.findViewById<View>(R.id.shimmerFollowingSection)
            if (shimmerFollowingSection != null) {
                shimmerFollowingSection.visibility = if (requestLoggedIn) View.VISIBLE else View.GONE
            }
        }
        
        homeLoadJob = activity.lifecycleScope.launch {
            try {
                // Load categories (Check cache first)
                val catTask = async(Dispatchers.IO) { 
                    PreloadCache.categories?.let { Result.success(it) } ?: repository.getTopCategories() 
                }
                
                // Load featured/live channels (Check cache first)
                val featuredTask = async(Dispatchers.IO) { 
                    PreloadCache.featuredStreams?.let { Result.success(it) } ?: run {
                        val langs = prefs.streamLanguages.toList()
                        repository.getFilteredLiveStreams(languages = if (langs.isNotEmpty()) langs else null, after = null, sort = "featured")
                    }
                }
                
                // Load following if logged in (Check owner-scoped cache first)
                val followingTask: Deferred<List<ChannelItem>>? =
                    if (requestLoggedIn && requestToken != null && requestOwnerKey != null) {
                        async(Dispatchers.IO) {
                            preloadedFollowing ?: try {
                                val response = repository.getFollowingLiveStreams(requestToken)
                                response.getOrNull()?.channels ?: emptyList()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList<ChannelItem>()
                            }
                        }
                    } else null

                // Process categories
                val catResult = catTask.await()
                val categories = catResult.getOrNull() ?: emptyList()
                withContext(Dispatchers.Main) {
                    if (requestGen != activeHomeLoadGeneration) return@withContext
                    if (categories.isNotEmpty()) {
                        binding.homeScreenContainer.homeCategoriesSection.visibility = View.VISIBLE
                        setupHomeCategoryAdapter(binding.homeScreenContainer.homeCategoriesRecycler, categories)
                        
                        // Add dynamic sections - defer to avoid UI freeze
                        binding.homeScreenContainer.homeDynamicSectionsContainer.removeAllViews()
                        
                        // Stagger the section creation to prevent UI jank
                        val sectionsToAdd = categories.filter { !prefs.isCategoryBlocked(it.name) }.take(5)
                        sectionsToAdd.forEachIndexed { index, category ->
                            binding.root.postDelayed({
                                if (!activity.isFinishing && !activity.isDestroyed && requestGen == activeHomeLoadGeneration) {
                                    addCategorySection(category)
                                }
                            }, (index * 50).toLong()) // 50ms delay between each section
                        }
                    } else {
                        binding.homeScreenContainer.homeCategoriesSection.visibility = View.GONE
                    }
                }

                // Process featured
                val featuredResult = featuredTask.await()
                val channels = featuredResult.getOrNull()?.channels ?: emptyList()
                val blocked = prefs.blockedCategories
                val filteredFeatured = channels.filter { !blocked.contains(it.categoryName) }.take(12)
                val topFeatured = filteredFeatured.take(6)

                withContext(Dispatchers.Main) {
                    if (requestGen != activeHomeLoadGeneration) return@withContext
                    if (topFeatured.isNotEmpty()) {
                        setupFeaturedHero(topFeatured)
                        binding.homeScreenContainer.homeFeaturedHero.root.visibility = View.VISIBLE
                    } else {
                        binding.homeScreenContainer.homeFeaturedHero.root.visibility = View.GONE
                    }
                }

                val followingChannels = followingTask?.await()
                val initialAction = evaluateHomeFollowingApplyAction(
                    requestGeneration = requestGen,
                    activeGeneration = activeHomeLoadGeneration,
                    requestLoggedIn = requestLoggedIn,
                    requestOwnerKey = requestOwnerKey,
                    requestToken = requestToken,
                    currentLoggedIn = prefs.isLoggedIn,
                    currentOwnerKey = currentOwnerKey(),
                    currentToken = prefs.authToken
                )
                when (initialAction) {
                    HomeFollowingApplyAction.APPLY_FOR_OWNER -> {
                        val safeChannels = followingChannels ?: emptyList()
                        val verifiedOwner = requestOwnerKey!!
                        // Share the full channel list with the following tab under its owner key
                        // so the Following tab gets an instant warm start without owner loss.
                        PreloadCache.setFollowingStreamsForTab(safeChannels, verifiedOwner)
                        val liveFollowingChannels = safeChannels.filter { it.isLive && !blocked.contains(it.categoryName) }

                        // Build live-story list: only recently watched channels that are live now,
                        // sorted by most recently watched (order of saved slugs).
                        val recentSlugs = prefs.getRecentWatchedSlugs()
                        val liveBySlug = liveFollowingChannels.associateBy { it.slug }
                        val storyChannels = recentSlugs
                            .mapNotNull { slug -> liveBySlug[slug] }
                            .distinctBy { it.slug }

                        withContext(Dispatchers.Main) {
                            val mainAction = evaluateHomeFollowingApplyAction(
                                requestGeneration = requestGen,
                                activeGeneration = activeHomeLoadGeneration,
                                requestLoggedIn = requestLoggedIn,
                                requestOwnerKey = requestOwnerKey,
                                requestToken = requestToken,
                                currentLoggedIn = prefs.isLoggedIn,
                                currentOwnerKey = currentOwnerKey(),
                                currentToken = prefs.authToken
                            )
                            if (mainAction != HomeFollowingApplyAction.APPLY_FOR_OWNER) {
                                if (mainAction == HomeFollowingApplyAction.CLEAR_AND_HIDE_FOR_GUEST) {
                                    clearFollowingRowsUi()
                                }
                                return@withContext
                            }
                            // Live stories row
                            if (storyChannels.isNotEmpty()) {
                                binding.homeScreenContainer.homeLiveStoriesSection.visibility = View.VISIBLE
                                setupLiveStoriesAdapter(storyChannels)
                            } else {
                                clearLiveStoriesRowUi()
                            }

                            // Following channels row (always all live, minus those shown as stories)
                            if (liveFollowingChannels.isNotEmpty()) {
                                binding.homeScreenContainer.homeFollowingSection.visibility = View.VISIBLE
                                setupHomeChannelAdapter(binding.homeScreenContainer.homeFollowingRecycler, liveFollowingChannels)
                            } else {
                                clearFollowingChannelsRowUi()
                            }
                        }
                    }
                    HomeFollowingApplyAction.CLEAR_AND_HIDE_FOR_GUEST -> {
                        withContext(Dispatchers.Main) {
                            if (requestGen != activeHomeLoadGeneration) return@withContext
                            clearFollowingRowsUi()
                        }
                    }
                    HomeFollowingApplyAction.IGNORE_STALE -> {
                        // Stale response from an earlier load or previous account — discard.
                    }
                }


                if (topFeatured.isNotEmpty() && !MobilePlayerActivity.isTvOrLowRamDevice(activity)) {
                    val enriched = topFeatured.map { ch ->
                        async(Dispatchers.IO) {
                            val detail = try { repository.getChannelDetails(ch.slug).getOrNull() } catch (_: Exception) { null }
                            if (detail != null) ch.copy(playbackUrl = detail.playbackUrl, chatroomId = detail.chatroom?.id)
                            else ch
                        }
                    }.awaitAll()
                    withContext(Dispatchers.Main) {
                        if (requestGen != activeHomeLoadGeneration) return@withContext
                        if (isHomeVisible) {
                            featuredHero?.updateChannels(enriched)
                            featuredHero?.retriggerCurrentPage(forceChat = true)
                        } else {
                            featuredHero?.updateChannels(enriched)
                        }
                    }
                }

                // Load popular clips
                val clipsResponse = try {
                    repository.getBrowseClips(sort = "view", time = "day", cursor = null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                
                val clips = clipsResponse?.clips ?: emptyList()
                withContext(Dispatchers.Main) {
                    if (requestGen != activeHomeLoadGeneration) return@withContext
                    if (clips.isNotEmpty()) {
                        binding.homeScreenContainer.homePopularClipsSection.visibility = View.VISIBLE
                        setupHomeClipAdapter(binding.homeScreenContainer.homePopularClipsRecycler, clips.take(12))
                        
                        // Header click navigates to Browse > Clips
                        binding.homeScreenContainer.homePopularClipsHeader.setOnClickListener {
                            activity.browseManager.showBrowseScreen(2) // Clips tab
                        }
                    } else {
                        binding.homeScreenContainer.homePopularClipsSection.visibility = View.GONE
                    }
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load home screen data", e)
            } finally {
                withContext(Dispatchers.Main) {
                    if (requestGen != activeHomeLoadGeneration) return@withContext
                    if (!prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
                        clearFollowingRowsUi()
                    }
                    binding.homeScreenContainer.homeSwipeRefresh.isRefreshing = false
                    binding.homeScreenContainer.homeSwipeRefresh.isEnabled = !activity.isTvDevice()
                    binding.homeScreenContainer.homeShimmerLayout.root.visibility = View.GONE
                    binding.homeScreenContainer.homeSwipeRefresh.visibility = View.VISIBLE
                    activity.homeDataLoaded = true

                    // Re-apply the hero mode after a refresh based on the tracked desired state:
                    // thumbnail while a channel is active (full or mini player), full hero
                    // otherwise. The old isMiniPlayerMode-only check wrongly restored the full
                    // hero (and its preview/chat) while watching full screen.
                    if (heroThumbnailDesired) enterThumbnailMode() else exitThumbnailMode()

                    // Clear preload cache after first successful load
                    PreloadCache.clear()
                }
            }
        }
    }

    private fun setupFeaturedHero(channels: List<ChannelItem>) {
        val heroRoot = binding.homeScreenContainer.homeFeaturedHero.root
        isHomeVisible = true
        if (featuredHero == null) {
            featuredHero = FeaturedHeroController(activity)
            featuredHero!!.bind(heroRoot, channels)
            // A channel may already be playing (e.g. user tapped a channel during startup,
            // before the hero existed). Apply the desired mode now so the freshly-built hero
            // doesn't start its own preview/chat behind the active stream.
            if (heroThumbnailDesired) featuredHero!!.enterThumbnailMode()
        } else {
            featuredHero!!.updateChannels(channels)
        }
        attachHeroScrollListener(heroRoot)
    }

    private fun attachHeroScrollListener(heroRoot: android.view.View) {
        if (scrollListenerAttached) return
        scrollListenerAttached = true
        val scrollView = binding.homeScreenContainer.homeScrollView
        scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            val heroVisible = scrollY < heroRoot.height
            if (heroVisible) onHeroScrolledBack() else onHeroScrolledOff()
            // Replaces MobilePlayerActivity's own listener on this view, so relay it too.
            activity.handleBottomNavScroll(scrollY)
        }
    }

    fun enterThumbnailMode() {
        heroThumbnailDesired = true
        featuredHero?.enterThumbnailMode()
    }

    fun exitThumbnailMode() {
        heroThumbnailDesired = false
        featuredHero?.exitThumbnailMode()
    }

    fun onHomeHidden() {
        isHomeVisible = false
        featuredHero?.onPause()
    }

    fun onHomeShown() {
        isHomeVisible = true
        if (isHeroScrollVisible) featuredHero?.onResume()
    }

    fun onPause() {
        featuredHero?.onPause()
    }

    fun onResume() {
        if (isHomeVisible && isHeroScrollVisible) featuredHero?.onResume()
    }

    fun onHeroScrolledOff() {
        if (!isHeroScrollVisible) return
        isHeroScrollVisible = false
        featuredHero?.onPause()
    }

    fun onHeroScrolledBack() {
        if (isHeroScrollVisible) return
        isHeroScrollVisible = true
        if (isHomeVisible) featuredHero?.onScrollResume()
    }

    fun onDestroy() {
        homeLoadJob?.cancel()
        homeLoadJob = null
        activeHomeLoadGeneration++
        featuredHero?.onDestroy()
        featuredHero = null
        scrollListenerAttached = false
    }

    fun applyTheme(palette: AppThemePalette = ThemeEngine.resolve(activity, prefs)) {
        val homeRoot = binding.homeScreenContainer.root
        ThemeEngine.applyToViewTree(homeRoot, palette)
        binding.homeScreenContainer.homeSwipeRefresh.setColorSchemeColors(palette.accent)
        if (palette.isMaterialYou) {
            binding.homeScreenContainer.homeSwipeRefresh.setProgressBackgroundColorSchemeColor(palette.surfaceElevated)
        }
        featuredHero?.applyTheme(palette)
        binding.homeScreenContainer.homeLiveStoriesRecycler.adapter?.notifyDataSetChanged()
        binding.homeScreenContainer.homeCategoriesRecycler.adapter?.notifyDataSetChanged()
        binding.homeScreenContainer.homeFollowingRecycler.adapter?.notifyDataSetChanged()
        binding.homeScreenContainer.homePopularClipsRecycler.adapter?.notifyDataSetChanged()
        val dynContainer = binding.homeScreenContainer.homeDynamicSectionsContainer
        for (i in 0 until dynContainer.childCount) {
            val section = dynContainer.getChildAt(i)
            ThemeEngine.applyToViewTree(section, palette)
            if (section is ViewGroup) {
                for (j in 0 until section.childCount) {
                    val child = section.getChildAt(j)
                    if (child is RecyclerView) {
                        child.adapter?.notifyDataSetChanged()
                    }
                }
            }
        }
    }

    private fun setupLiveStoriesAdapter(channels: List<ChannelItem>) {
        val recycler = binding.homeScreenContainer.homeLiveStoriesRecycler
        val adapter = LiveStoryAdapter { channel ->
            activity.openChannel(channel)
        }
        recycler.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        recycler.adapter = adapter
        adapter.submitList(channels)
    }

    private fun setupHomeChannelAdapter(recyclerView: RecyclerView?, channels: List<ChannelItem>) {
        if (recyclerView == null) return
        
        if (recyclerView.layoutManager == null) {
            recyclerView.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false).apply {
                isItemPrefetchEnabled = false // Disable prefetch for lazy loading
            }
        }
        
        // Cache views for better scroll performance
        recyclerView.setItemViewCacheSize(10)
        
        // Add SnapHelper for slider behavior (Phone only; skip on tablet & TV for mouse/D-pad)
        val isTabletOrTv = activity.resources.getBoolean(R.bool.is_tablet) || activity.isTvDevice()
        if (!isTabletOrTv && recyclerView.onFlingListener == null) {
            LinearSnapHelper().attachToRecyclerView(recyclerView)
        }
        
        // Simple inline adapter for now
        recyclerView.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            
            inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                val thumbnail: ImageView = view.findViewById(R.id.channelThumbnail)
                val profilePic: ImageView = view.findViewById(R.id.channelProfilePic)
                val username: TextView = view.findViewById(R.id.channelUsername)
                val category: TextView = view.findViewById(R.id.channelCategory)
                val streamerName: TextView = view.findViewById(R.id.channelStreamerName)
                val viewerCount: TextView = view.findViewById(R.id.viewerCount)
                val tagsContainer: LinearLayout = view.findViewById(R.id.tagsContainer)
            }
            
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val view = activity.layoutInflater.inflate(R.layout.item_home_channel_card, parent, false)
                return ViewHolder(view)
            }
            
            override fun getItemCount(): Int = channels.size
            
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                if (holder !is ViewHolder) return
                val channel = channels[position]
                val palette = ThemeEngine.resolve(activity, prefs)
                ThemeEngine.applyToViewTree(holder.itemView, palette)
                
                // Thumbnail
                // Try to use provided thumbnail, or construct one if missing
                var thumbnailUrl = channel.thumbnailUrl
                if (thumbnailUrl.isNullOrEmpty()) {
                     thumbnailUrl = "https://images.kick.com/video_thumbnails/${channel.slug}/uuid/fullsize"
                }
                
                val profileUrl = channel.getEffectiveProfilePicUrl()

                val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
                
                // Only reload if URL changed
                if (holder.thumbnail.tag != thumbnailUrl) {
                    holder.thumbnail.tag = thumbnailUrl
                    Glide.with(activity)
                        .load(thumbnailUrl)
                        .override(640, 360)
                        .signature(ThumbnailCacheHelper.getCacheSignature())
                        .placeholder(ShimmerDrawable(isCircle = false))
                        .thumbnail(Glide.with(activity).load(thumbnailUrl).override(50))
                        .error(
                            Glide.with(activity)
                                .load(defaultThumb)
                                .override(240, 135)
                                .transform(jp.wasabeef.glide.transformations.BlurTransformation(25, 3))
                        )
                        .into(holder.thumbnail)
                }
                
                // Profile pic - use effective URL (profileUrl already defined above)
                if (holder.profilePic.tag != profileUrl) {
                    holder.profilePic.tag = profileUrl
                    Glide.with(activity)
                        .load(profileUrl)
                        .circleCrop()
                        .placeholder(R.drawable.default_avatar)
                        .thumbnail(Glide.with(activity).load(profileUrl).override(100))
                        .into(holder.profilePic)
                }
                
                holder.username.text = channel.username
                holder.category.text = CategoryUtils.getLocalizedCategoryName(activity, channel.categoryName, channel.categorySlug)
                holder.streamerName.text = channel.title ?: channel.username
                
                // Viewer count
                val viewers = channel.viewerCount
                holder.viewerCount.text = activity.getString(R.string.watching_count_label, activity.formatViewerCount(viewers.toLong()))
                
                // Tags
                holder.tagsContainer.removeAllViews()
                
                // Language Tag
                if (!channel.language.isNullOrEmpty()) {
                    val langView = TextView(activity).apply {
                        text = activity.getLanguageName(channel.language)
                        setTextColor(if (palette.isMaterialYou) palette.textSecondary else Color.WHITE)
                        textSize = 10f
                        setPadding(16, 6, 16, 6)
                        setBackgroundResource(R.drawable.bg_tag)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = 8 }
                    }
                    ThemeEngine.applyToView(langView, palette)
                    holder.tagsContainer.addView(langView)
                }
                
                channel.tags?.take(2)?.forEach { tag ->
                    val tagView = TextView(activity).apply {
                        text = tag
                        setTextColor(if (palette.isMaterialYou) palette.textSecondary else Color.WHITE)
                        textSize = 10f
                        setPadding(16, 6, 16, 6)
                        setBackgroundResource(R.drawable.bg_tag)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = 8 }
                    }
                    ThemeEngine.applyToView(tagView, palette)
                    holder.tagsContainer.addView(tagView)
                }

                if (holder.tagsContainer.childCount > 0) {
                    holder.tagsContainer.visibility = View.VISIBLE
                } else {
                    holder.tagsContainer.visibility = View.GONE
                }
                
                // Click to watch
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

    private fun setupHomeCategoryAdapter(recyclerView: RecyclerView?, categories: List<TopCategory>) {
        if (recyclerView == null) return
        
        if (recyclerView.layoutManager == null) {
            recyclerView.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false).apply {
                isItemPrefetchEnabled = false // Disable prefetch for lazy loading
            }
        }
        
        // Cache views for better scroll performance
        recyclerView.setItemViewCacheSize(10)
        
        // Add SnapHelper for slider behavior (skip on TV for mouse/D-pad usability)
        val isTabletOrTv = activity.resources.getBoolean(R.bool.is_tablet) || activity.isTvDevice()
        if (!isTabletOrTv && recyclerView.onFlingListener == null) {
            LinearSnapHelper().attachToRecyclerView(recyclerView)
        }
        
        recyclerView.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            
            inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                val image: ImageView = view.findViewById(R.id.categoryImage)
                val blurredBg: ImageView = view.findViewById(R.id.categoryBlurredBg)
                val name: TextView = view.findViewById(R.id.categoryName)
                val viewers: TextView = view.findViewById(R.id.categoryViewers)
            }
            
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val view = activity.layoutInflater.inflate(R.layout.item_home_category, parent, false)
                return ViewHolder(view)
            }
            
            override fun getItemCount(): Int = categories.size
            
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                if (holder !is ViewHolder) return
                val category = categories[position]
                ThemeEngine.applyToViewTree(holder.itemView, ThemeEngine.resolve(activity, prefs))
                
                holder.name.text = CategoryUtils.getLocalizedCategoryName(activity, category.name, category.slug)
                holder.viewers.text = activity.getString(R.string.viewer_count_label, activity.formatViewerCount(category.viewers.toLong()))
                
                val url = category.banner?.src
                if (!url.isNullOrEmpty()) {
                    // Load main image - only reload if URL changed
                    if (holder.image.tag != url) {
                        holder.image.tag = url
                        Glide.with(activity)
                            .load(url)
                            .placeholder(ShimmerDrawable(isCircle = false))
                            .thumbnail(Glide.with(activity).load(url).override(50))
                            .into(holder.image)
                    }
                    
                    // Load blurred background - only reload if URL changed
                    val blurTag = "${url}_blur"
                    if (holder.blurredBg.tag != blurTag) {
                        holder.blurredBg.tag = blurTag
                        Glide.with(activity)
                            .load(url)
                            .override(240, 135)
                            .transform(jp.wasabeef.glide.transformations.BlurTransformation(25, 3))
                            .into(holder.blurredBg)
                    }
                }
                
                // Click to open category details
                holder.itemView.setOnClickListener {
                    activity.browseManager.openCategoryDetails(category)
                }
            }
        }
    }

    private fun addCategorySection(category: TopCategory) {
        val container = binding.homeScreenContainer.homeDynamicSectionsContainer
        
        // Root container for this section (no background)
        val sectionRoot = LinearLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (24 * activity.resources.displayMetrics.density).toInt()
            }
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE // Initially GONE, will show when data loads
        }
        
        // Add to container IMMEDIATELY to preserve order
        container.addView(sectionRoot)

        // Create Header
        val headerLayout = LinearLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                val px16 = (16 * activity.resources.displayMetrics.density).toInt()
                val px8 = (8 * activity.resources.displayMetrics.density).toInt()
                setPadding(px16, px8, px16, px8)
            }
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            
            isClickable = true
            isFocusable = true
            val outValue = android.util.TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            
            setOnClickListener {
                activity.browseManager.openCategoryDetails(category)
            }
        }
        
        val sectionPalette = ThemeEngine.resolve(activity, prefs)
        val titleView = TextView(activity).apply {
            text = CategoryUtils.getLocalizedCategoryName(activity, category.name, category.slug)
            setTextColor(sectionPalette.textPrimary)
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        
        val icon = ImageView(activity).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(sectionPalette.textPrimary)
            val size = (24 * activity.resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
        
        headerLayout.addView(titleView)
        headerLayout.addView(icon)
        
        // Create RecyclerView
        val recycler = RecyclerView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            clipToPadding = false
            val px16 = (16 * activity.resources.displayMetrics.density).toInt()
            setPadding(px16, 0, px16, 0)
            layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
            if (onFlingListener == null) {
                val isTabletOrTv = activity.resources.getBoolean(R.bool.is_tablet) || activity.isTvDevice()
                if (!isTabletOrTv) {
                    LinearSnapHelper().attachToRecyclerView(this)
                }
            }
        }

        sectionRoot.addView(headerLayout)
        sectionRoot.addView(recycler)
        
        // Fetch channels
        activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val langs = prefs.streamLanguages.toList().takeIf { it.isNotEmpty() }
                val result = repository.getFilteredLiveStreams(
                    categoryId = category.id,
                    languages = langs
                )
                val channels = result.getOrNull()?.channels ?: emptyList()
                
                withContext(Dispatchers.Main) {
                    if (channels.isNotEmpty()) {
                        sectionRoot.visibility = View.VISIBLE
                        setupHomeChannelAdapter(recycler, channels)
                    } else {
                         // Remove empty sections to prevent gaps
                         container.removeView(sectionRoot)
                    }
                }
            } catch (_: Exception) {
                // Silently ignore errors
            }
        }
    }

    private fun setupHomeClipAdapter(recyclerView: RecyclerView?, clips: List<BrowseClip>) {
        if (recyclerView == null) return
        
        if (recyclerView.layoutManager == null) {
            recyclerView.layoutManager = LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false).apply {
                isItemPrefetchEnabled = false
            }
        }
        
        recyclerView.setItemViewCacheSize(10)
        
        val isTabletOrTv = activity.resources.getBoolean(R.bool.is_tablet) || activity.isTvDevice()
        if (!isTabletOrTv && recyclerView.onFlingListener == null) {
            LinearSnapHelper().attachToRecyclerView(recyclerView)
        }
        
        recyclerView.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            
            inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                val thumbnail: ImageView = view.findViewById(R.id.clipThumbnail)
                val durationBadge: TextView = view.findViewById(R.id.durationBadge)
                val viewCount: TextView = view.findViewById(R.id.viewCount)
                val matureBadge: TextView = view.findViewById(R.id.matureBadge)
                val channelAvatar: ImageView = view.findViewById(R.id.channelAvatar)
                val title: TextView = view.findViewById(R.id.clipTitle)
                val channelName: TextView = view.findViewById(R.id.channelName)
            }
            
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val view = activity.layoutInflater.inflate(R.layout.item_home_clip_card, parent, false)
                return ViewHolder(view)
            }
            
            override fun getItemCount(): Int = clips.size
            
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                if (holder !is ViewHolder) return
                val clip = clips[position]
                ThemeEngine.applyToViewTree(holder.itemView, ThemeEngine.resolve(activity, prefs))
                
                // Title
                holder.title.text = clip.title ?: activity.getString(R.string.video_default_title)
                
                // Channel name
                holder.channelName.text = clip.channel?.username ?: clip.creator?.username ?: ""
                
                // Duration badge
                val durationSeconds = clip.duration ?: 0
                holder.durationBadge.text = formatClipDuration(durationSeconds)
                
                // View count
                val views = clip.views ?: clip.viewCount ?: 0
                holder.viewCount.text = activity.formatViewerCount(views.toLong())
                
                // Mature badge
                holder.matureBadge.visibility = if (clip.isMature == true) View.VISIBLE else View.GONE
                
                // Thumbnail
                val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
                Glide.with(activity)
                    .load(clip.thumbnailUrl ?: defaultThumb)
                    .override(640, 360)
                    .placeholder(ShimmerDrawable(isCircle = false))
                    .thumbnail(Glide.with(activity).load(clip.thumbnailUrl).override(50))
                    .error(Glide.with(activity).load(defaultThumb).override(640, 360).placeholder(ShimmerDrawable(isCircle = false)))
                    .into(holder.thumbnail)
                
                // Channel avatar
                val avatarUrl = clip.channel?.profilePicture
                Glide.with(activity)
                    .load(avatarUrl)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .into(holder.channelAvatar)
                
                // Click to open clip
                holder.itemView.setOnClickListener {
                    openClip(clips, position)
                }
                
                // Avatar click opens channel profile
                holder.channelAvatar.setOnClickListener {
                    val slug = clip.channel?.slug
                    if (!slug.isNullOrEmpty()) {
                        activity.channelProfileManager.openChannelProfile(slug)
                    }
                }
            }
        }
    }
    
    private fun openClip(clips: List<BrowseClip>, position: Int) {
        val clip = clips[position]
        val clipUrl = clip.clipUrl ?: clip.videoUrl
        if (clipUrl.isNullOrEmpty()) {
            return
        }
        
        // Convert to ClipPlayDetails for feed
        val feedClips = clips.map { browseClip ->
            ClipPlayDetails(
                id = browseClip.id,
                livestreamId = browseClip.livestreamId,
                categoryId = browseClip.categoryId,
                channelId = browseClip.channelId,
                userId = browseClip.userId,
                title = browseClip.title,
                clipUrl = browseClip.clipUrl,
                thumbnailUrl = browseClip.thumbnailUrl,
                videoUrl = browseClip.videoUrl,
                views = browseClip.views,
                viewCount = browseClip.viewCount,
                duration = browseClip.duration,
                startedAt = browseClip.startedAt,
                createdAt = browseClip.createdAt,
                vodStartsAt = browseClip.vodStartsAt?.toLong(),
                isMature = browseClip.isMature,
                vod = null,
                category = browseClip.category?.let { 
                    ClipCategory(id = it.id.toLong(), name = it.name, slug = it.slug)
                },
                creator = browseClip.creator?.let {
                    ClipCreator(id = it.id, username = it.username, slug = it.slug, profilePicture = null)
                },
                channel = browseClip.channel?.let {
                    ClipChannel(id = it.id, username = it.username, slug = it.slug, profilePicture = it.profilePicture)
                }
            )
        }
        
        activity.clipFeedManager.openFeed(feedClips, position, initialCursor = null, sort = "view", time = "day")
    }
    
    private fun formatClipDuration(seconds: Int): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, secs)
        }
    }
}

internal enum class HomeFollowingApplyAction {
    APPLY_FOR_OWNER,
    CLEAR_AND_HIDE_FOR_GUEST,
    IGNORE_STALE
}

internal fun evaluateHomeFollowingApplyAction(
    requestGeneration: Long,
    activeGeneration: Long,
    requestLoggedIn: Boolean,
    requestOwnerKey: String?,
    requestToken: String?,
    currentLoggedIn: Boolean,
    currentOwnerKey: String?,
    currentToken: String?
): HomeFollowingApplyAction {
    if (requestGeneration != activeGeneration) {
        return HomeFollowingApplyAction.IGNORE_STALE
    }
    if (!currentLoggedIn || currentOwnerKey.isNullOrBlank() || currentToken.isNullOrBlank()) {
        return HomeFollowingApplyAction.CLEAR_AND_HIDE_FOR_GUEST
    }
    if (!requestLoggedIn || requestOwnerKey.isNullOrBlank() || requestToken.isNullOrBlank()) {
        return HomeFollowingApplyAction.IGNORE_STALE
    }
    if (requestOwnerKey != currentOwnerKey || requestToken != currentToken) {
        return HomeFollowingApplyAction.IGNORE_STALE
    }
    return HomeFollowingApplyAction.APPLY_FOR_OWNER
}

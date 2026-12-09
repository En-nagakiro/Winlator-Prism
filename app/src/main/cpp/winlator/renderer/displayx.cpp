#include <sys/socket.h>
#include <unistd.h>
#include <stdlib.h>
#include <fcntl.h>
#include <sys/epoll.h>
#include <sys/un.h>
#include <string.h>
#include <thread>
#include <mutex>

#include <android/api-level.h>
#include <android/log.h>
#include <android/hardware_buffer.h>
#include <android/surface_control.h>
#include <android/native_window_jni.h>
#include <android/native_window.h>

#include "displayx.hpp"

#define LOG_TAG "DisplayX"
#define printf(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

using PFNASURFACETRANSACTIONSETPOSITION = void (*)(ASurfaceTransaction*, ASurfaceControl*, int32_t, int32_t);
using PFNASURFACETRANSACTIONSETBUFFER = void (*)(ASurfaceTransaction*, ASurfaceControl*, AHardwareBuffer*, int);
using PFNASURFACETRANSACTIONSETGEOMETRY = void (*)(ASurfaceTransaction*, ASurfaceControl*, const ARect&, const ARect&, int32_t);
using PFNASURFACETRANSACTIONSETZORDER = void (*)(ASurfaceTransaction*, ASurfaceControl*, int32_t);
using PFNASURFACETRANSACTIONSETVISIBILITY = void (*)(ASurfaceTransaction*, ASurfaceControl*, enum ASurfaceTransactionVisibility);
using PFNASURFACETRANSACTIONSETBUFFERTRANSPARENCY = void (*)(ASurfaceTransaction*, ASurfaceControl*, enum ASurfaceTransactionTransparency);
using PFNASURFACETRANSACTIONSETBUFFERALPHA = void (*)(ASurfaceTransaction*, ASurfaceControl*, float);
using PFNASURFACETRANSACTIONSETBUFFERDATASPACE = void (*)(ASurfaceTransaction*, ASurfaceControl*, enum ADataSpace data_space);
using PFNASURFACETRANSACTIONSETHDRMETADATA_SMPTE2086 = void (*)(ASurfaceTransaction*, ASurfaceControl*, struct AHdrMetadata_smpte2086*);
using PFNASURFACETRANSACTIONSETHDRMETADATA_CTA861_3 = void (*)(ASurfaceTransaction*, ASurfaceControl*, struct AHdrMetadata_cta861_3*);
using PFNASURFACETRANSACTIONSTATSGETPRESENTFENCEFD = int (*)(ASurfaceTransactionStats*);
using PFNASURFACETRANSACTIONREPARENT = void (*)(ASurfaceTransaction*, ASurfaceControl*, ASurfaceControl*);
using PFNASURFACETRANSACTIONSETONCOMPLETE = void (*)(ASurfaceTransaction*, void*, void (*)(void*, ASurfaceTransactionStats*));
using PFNASURFACETRANSACTIONSETENABLEBACKPRESSURE = void (*)(ASurfaceTransaction*, ASurfaceControl*, bool);
using PFNASURFACETRANSACTIONSETFRAMETIMELINE = void (*)(ASurfaceTransaction*, AVsyncId);
using PFNASURFACETRANSACTIONCREATE = ASurfaceTransaction* (*)();
using PFNASURFACETRANSACTIONDELETE = void (*)(ASurfaceTransaction*);
using PFNASURFACETRANSACTIONAPPLY = void (*)(ASurfaceTransaction*);

using PFNASURFACECONTROLACQUIRE = void (*)(ASurfaceControl*);
using PFNASURFACECONTROLRELEASE = void (*)(ASurfaceControl*);
using PFNASURFACECONTROLCREATE = ASurfaceControl* (*)(ASurfaceControl*, const char*);
using PFNASURFACECONTROLCREATEFROMWINDOW = ASurfaceControl* (*)(ANativeWindow*, const char*);

using PFNACHOREOGRAPHERGETINSTANCE = AChoreographer* (*)();
using PFNACHOREOGRAPHERPOSTFRAMECALLBACK64 = void (*)(AChoreographer*, AChoreographer_frameCallback64, void*);
using PFNACHOREOGRAPHERPOSTVSYNCCALLBACK = void (*)(AChoreographer*, AChoreographer_vsyncCallback, void*);
using PFNACHOREOGRAPHERGETFRAMETIMELINEVSYNCID = AVsyncId (*)(const AChoreographerFrameCallbackData*, size_t);
using PFNACHOREOGRAPHERGETPREFERREDTIMELINEINDEX = size_t (*)(const AChoreographerFrameCallbackData*);


using PFNAPERFORMANCEHINTGETMANAGER = APerformanceHintManager* (*)();
using PFNAPERFORMANCEHINTCREATESESSION = APerformanceHintSession* (*)(APerformanceHintManager*, const int32_t*, size_t, int64_t);
using PFNAPERFORMANCEHINTREPORTACTUALWORKDURATION = int (*)(APerformanceHintSession*, int64_t);
using PFNAPERFORMANCEHINTUPDATETARGETWORKDURATION = int (*)(APerformanceHintSession*, int64_t);
using PFNAPERFORMANCEHINTCLOSESESSION = void (*)(APerformanceHintSession*);

static PFNASURFACETRANSACTIONSETPOSITION pfnASurfaceTransactionSetPosition = nullptr;
static PFNASURFACETRANSACTIONSETBUFFER pfnASurfaceTransactionSetBuffer = nullptr;
static PFNASURFACETRANSACTIONSETGEOMETRY pfnASurfaceTransactionSetGeometry = nullptr;
static PFNASURFACETRANSACTIONSETZORDER pfnASurfaceTransactionSetZOrder = nullptr;
static PFNASURFACETRANSACTIONSETVISIBILITY pfnASurfaceTransactionSetVisibility = nullptr;
static PFNASURFACETRANSACTIONSETBUFFERALPHA pfnASurfaceTransactionSetBufferAlpha = nullptr;
static PFNASURFACETRANSACTIONSETBUFFERDATASPACE pfnASurfaceTransactionSetBufferDataSpace = nullptr;
static PFNASURFACETRANSACTIONSETHDRMETADATA_SMPTE2086 pfnASurfaceTransactionSetHdrMetadataSmpte2086 = nullptr;
static PFNASURFACETRANSACTIONSETHDRMETADATA_CTA861_3 pfnASurfaceTransactionSetHdrMetadataCta8613 = nullptr;
static PFNASURFACETRANSACTIONSETBUFFERTRANSPARENCY pfnASurfaceTransactionSetBufferTransparency = nullptr;
static PFNASURFACETRANSACTIONREPARENT pfnASurfaceTransactionReparent = nullptr;
static PFNASURFACETRANSACTIONSETONCOMPLETE pfnASurfaceTransactionSetOnComplete = nullptr;
static PFNASURFACETRANSACTIONSETENABLEBACKPRESSURE pfnASurfaceTransactionSetEnableBackPressure = nullptr;
static PFNASURFACETRANSACTIONSTATSGETPRESENTFENCEFD pfnASurfaceTransactionStatsGetPresentFenceFd = nullptr;
static PFNASURFACETRANSACTIONSETFRAMETIMELINE pfnASurfaceTransactionSetFrameTimeline = nullptr;
static PFNASURFACETRANSACTIONCREATE pfnASurfaceTransactionCreate = nullptr;
static PFNASURFACETRANSACTIONDELETE pfnASurfaceTransactionDelete = nullptr;
static PFNASURFACETRANSACTIONAPPLY pfnASurfaceTransactionApply = nullptr;

static PFNASURFACECONTROLACQUIRE pfnASurfaceControlAcquire = nullptr;
static PFNASURFACECONTROLRELEASE pfnASurfaceControlRelease = nullptr;
static PFNASURFACECONTROLCREATE pfnASurfaceControlCreate = nullptr;
static PFNASURFACECONTROLCREATEFROMWINDOW pfnASurfaceControlCreateFromWindow = nullptr;

static PFNACHOREOGRAPHERGETINSTANCE pfnAChoreographerGetInstance = nullptr;
static PFNACHOREOGRAPHERPOSTFRAMECALLBACK64 pfnAChoreographerPostFrameCallback64 = nullptr;
static PFNACHOREOGRAPHERPOSTVSYNCCALLBACK pfnAChoreographerPostVsyncCallback = nullptr;
static PFNACHOREOGRAPHERGETFRAMETIMELINEVSYNCID pfnAChoreographerGetFrameTimelineVsyncId = nullptr;
static PFNACHOREOGRAPHERGETPREFERREDTIMELINEINDEX pfnAChoreographerGetPreferredTimelineIndex = nullptr;

static PFNAPERFORMANCEHINTGETMANAGER pfnAPerformanceHintGetManager = nullptr;
static PFNAPERFORMANCEHINTCREATESESSION pfnAPerformanceHintCreateSession = nullptr;
static PFNAPERFORMANCEHINTREPORTACTUALWORKDURATION pfnAPerformanceHintReportActualWorkDuration = nullptr;
static PFNAPERFORMANCEHINTUPDATETARGETWORKDURATION pfnAPerformanceHintUpdateTargetWorkDuration = nullptr;
static PFNAPERFORMANCEHINTCLOSESESSION pfnAPerformanceHintCloseSession = nullptr;

int64_t DisplayX::getCurrentTimeNanos() {
    struct timespec ts{};

    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

void DisplayX::onFrameCallback64(int64_t frameTimeNanos, void* data) {
    std::unique_ptr<FrameCallback> callback(static_cast<FrameCallback*>(data));
    auto* self = callback->self;
    if (self->stopped || callback->generation != self->frameGeneration.load()) return;
    if (self->stopped) return;
   
    if (self->cursorUpdate && !self->paused) {
        self->cursorLock.notify();
    }
    
    {
        auto lock = self->windowLock.lock();
        if (!self->presentRequests.empty() && self->presentRR) {
            self->requestUpdate = true;
            self->windowLock.notify();
        }
    }
    
    pfnAChoreographerPostFrameCallback64(self->choreographer, DisplayX::onFrameCallback64, callback.release());
}

void DisplayX::onVsyncCallback(const AChoreographerFrameCallbackData* callbackData, void* data) {
    std::unique_ptr<FrameCallback> callback(static_cast<FrameCallback*>(data));
    auto* self = callback->self;
    if (self->stopped || callback->generation != self->frameGeneration.load()) return;
   
    if (self->cursorUpdate && !self->paused) {
        self->cursorLock.notify();
    }
    
    if (self->stopped) return;
    size_t index = pfnAChoreographerGetPreferredTimelineIndex(callbackData);
    AVsyncId id = pfnAChoreographerGetFrameTimelineVsyncId(callbackData, index);
    

    {
        auto lock = self->windowLock.lock();
        self->vsyncId = id;
        if (!self->presentRequests.empty() && self->presentRR) {
            self->requestUpdate = true;
            self->windowLock.notify();
        }
    }
    
    pfnAChoreographerPostVsyncCallback(self->choreographer, DisplayX::onVsyncCallback, callback.release());
}

static ADataSpace colorSpaceToADataSpace(uint32_t& colorSpace) {
    switch (colorSpace) {
        case VK_COLOR_SPACE_SRGB_NONLINEAR_KHR:
            return ADATASPACE_SRGB;
        case VK_COLOR_SPACE_HDR10_ST2084_EXT:
            return ADATASPACE_BT2020_PQ;
        case VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT:
            return ADATASPACE_SCRGB_LINEAR;
        default:
            return ADATASPACE_SRGB;
    }
}

struct DisplayX::CompletionPacer {
    using Clock = std::chrono::steady_clock;
    using TimePoint = Clock::time_point;

    struct Group {
        std::shared_ptr<DisplayXPeer> peer;
        std::vector<displayx_wire::Completion> values;
    };

    struct PendingDeadline {
        uint64_t swapchainKey;
        uint64_t presentId;
        uint32_t imageIndex;
        TimePoint releaseAfter;
    };

    struct DeferredEntry {
        TimePoint releaseAfter;
        int clientFd;
        uint64_t swapchainKey;
        std::shared_ptr<DisplayXPeer> peer;
        displayx_wire::Completion completion;
    };

    int wakeFd{-1};
    std::atomic<int> activeLimit{0};
    std::atomic_bool stopped{false};
    std::atomic_bool hasDeferred{false};
    std::mutex mutex;
    int lastLimit{0};
    std::unordered_map<uint64_t, TimePoint> swapchainDeadlines;
    std::deque<PendingDeadline> presentDeadlines;
    std::deque<DeferredEntry> deferred;

    CompletionPacer() : wakeFd(eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC)) {}
    ~CompletionPacer() {
        if (wakeFd >= 0) close(wakeFd);
    }
    CompletionPacer(const CompletionPacer&) = delete;
    CompletionPacer& operator=(const CompletionPacer&) = delete;

    static uint64_t makeKey(int fd, uint8_t id) {
        return (uint64_t(uint32_t(fd)) << 8) | id;
    }

    static TimePoint advanceDeadline(TimePoint& deadline, TimePoint now, int limit) {
        if (limit <= 0) return TimePoint{};
        const auto period = std::chrono::nanoseconds(1000000000LL / limit);
        if (deadline == TimePoint{}) {
            deadline = now + period;
        } else {
            deadline = std::max(deadline + period, now);
        }
        return deadline;
    }

    static void sendGroups(const std::unordered_map<DisplayXPeer*, Group>& groups) {
        for (const auto& entry : groups) {
            const auto& group = entry.second;
            auto packet = displayx_wire::completion(group.values);
            std::lock_guard<std::mutex> lock(group.peer->outputLock);
            if (group.peer->connected && !displayx_wire::sendPacket(group.peer->fd, packet)) {
                group.peer->connected = false;
                shutdown(group.peer->fd, SHUT_RDWR);
            }
        }
    }

    void wake() {
        if (wakeFd >= 0) {
            const uint64_t value = 1;
            const ssize_t ignored = write(wakeFd, &value, sizeof(value));
            (void)ignored;
        }
    }

    void stop() {
        stopped.store(true, std::memory_order_release);
        wake();
    }

    void syncLimit(int rawLimit) {
        const int limit = std::clamp(rawLimit, 0, 1000);
        activeLimit.store(limit, std::memory_order_relaxed);
        std::lock_guard<std::mutex> lock(mutex);
        if (limit != lastLimit) {
            lastLimit = limit;
            swapchainDeadlines.clear();
            if (limit <= 0) presentDeadlines.clear();
        }
    }

    TimePoint schedulePresent(uint64_t swapchainKey, uint64_t presentId, uint32_t imageIndex,
                              bool expectsCompletion, int rawLimit) {
        const int limit = std::clamp(rawLimit, 0, 1000);
        activeLimit.store(limit, std::memory_order_relaxed);
        std::lock_guard<std::mutex> lock(mutex);
        if (limit != lastLimit) {
            lastLimit = limit;
            swapchainDeadlines.clear();
            if (limit <= 0) presentDeadlines.clear();
        }
        if (limit <= 0) return TimePoint{};
        const TimePoint deadline = advanceDeadline(swapchainDeadlines[swapchainKey], Clock::now(), limit);
        if (expectsCompletion) {
            presentDeadlines.push_back({swapchainKey, presentId, imageIndex, deadline});
            while (presentDeadlines.size() > 64) presentDeadlines.pop_front();
        }
        return deadline;
    }

    TimePoint takeDeadlineLocked(uint64_t swapchainKey, uint64_t presentId, uint32_t imageIndex) {
        for (size_t i = 0; i < presentDeadlines.size(); ++i) {
            const auto& entry = presentDeadlines[i];
            if (entry.swapchainKey == swapchainKey &&
                entry.presentId == presentId &&
                entry.imageIndex == imageIndex) {
                const TimePoint deadline = entry.releaseAfter;
                // Remove this entry and any earlier superseded entries for the same swapchain.
                std::deque<PendingDeadline> remaining;
                for (size_t j = 0; j < presentDeadlines.size(); ++j) {
                    if (j == i) continue;
                    if (j < i && presentDeadlines[j].swapchainKey == swapchainKey) continue;
                    remaining.push_back(presentDeadlines[j]);
                }
                presentDeadlines.swap(remaining);
                return deadline;
            }
        }
        return TimePoint{};
    }

    void enqueueOrSend(const std::vector<std::unique_ptr<PresentRequest>>& requests) {
        if (stopped.load(std::memory_order_relaxed) ||
            (activeLimit.load(std::memory_order_relaxed) <= 0 &&
             !hasDeferred.load(std::memory_order_acquire))) {
            std::unordered_map<DisplayXPeer*, Group> groups;
            for (const auto& request : requests) {
                if (!request->peer || (request->presentId == UINT64_MAX && request->presentMode != VK_PRESENT_MODE_FIFO_KHR))
                    continue;
                auto& group = groups[request->peer.get()];
                group.peer = request->peer;
                group.values.push_back({request->swapchainId, request->presentId, request->imageIndex});
            }
            if (!groups.empty()) sendGroups(groups);
            return;
        }

        std::unordered_map<DisplayXPeer*, Group> immediateGroups;
        bool needWake = false;
        {
            std::lock_guard<std::mutex> lock(mutex);
            const bool isStopped = stopped.load(std::memory_order_relaxed);
            const int limit = activeLimit.load(std::memory_order_relaxed);
            const TimePoint now = Clock::now();
            for (const auto& request : requests) {
                if (!request->peer || (request->presentId == UINT64_MAX && request->presentMode != VK_PRESENT_MODE_FIFO_KHR))
                    continue;
                const uint64_t swapKey = makeKey(request->clientFd, request->swapchainId);
                const TimePoint deadline = takeDeadlineLocked(swapKey, request->presentId, request->imageIndex);
                bool hasPeerDeferred = false;
                TimePoint lastPeerDeadline{};
                for (const auto& entry : deferred) {
                    if (entry.peer.get() == request->peer.get()) {
                        if (!hasPeerDeferred || entry.releaseAfter > lastPeerDeadline) {
                            lastPeerDeadline = entry.releaseAfter;
                        }
                        hasPeerDeferred = true;
                    }
                }
                if (!isStopped &&
                    (hasPeerDeferred || (limit > 0 && deadline != TimePoint{} && now < deadline))) {
                    const TimePoint effective = limit <= 0
                        ? TimePoint::min()
                        : (hasPeerDeferred ? std::max(deadline, lastPeerDeadline) : deadline);
                    deferred.push_back({
                        effective,
                        request->clientFd,
                        swapKey,
                        request->peer,
                        {request->swapchainId, request->presentId, request->imageIndex}
                    });
                    hasDeferred.store(true, std::memory_order_release);
                    needWake = true;
                } else {
                    auto& group = immediateGroups[request->peer.get()];
                    group.peer = request->peer;
                    group.values.push_back({request->swapchainId, request->presentId, request->imageIndex});
                }
            }
        }
        if (!immediateGroups.empty()) sendGroups(immediateGroups);
        if (needWake) wake();
    }

    void flushDue(bool forceAll = false) {
        std::unordered_map<DisplayXPeer*, Group> readyGroups;
        {
            std::lock_guard<std::mutex> lock(mutex);
            if (deferred.empty()) {
                hasDeferred.store(false, std::memory_order_release);
                return;
            }
            const bool drainAll = forceAll ||
                stopped.load(std::memory_order_relaxed) ||
                activeLimit.load(std::memory_order_relaxed) <= 0;
            const TimePoint now = Clock::now();
            for (auto it = deferred.begin(); it != deferred.end();) {
                if (!it->peer || !it->peer->connected.load(std::memory_order_relaxed)) {
                    it = deferred.erase(it);
                } else if (drainAll || it->releaseAfter <= now) {
                    auto& group = readyGroups[it->peer.get()];
                    group.peer = it->peer;
                    group.values.push_back(it->completion);
                    it = deferred.erase(it);
                } else {
                    ++it;
                }
            }
            hasDeferred.store(!deferred.empty(), std::memory_order_release);
        }
        if (!readyGroups.empty()) sendGroups(readyGroups);
    }

    void dropSwapchain(uint64_t swapchainKey) {
        std::unordered_map<DisplayXPeer*, Group> readyGroups;
        {
            std::lock_guard<std::mutex> lock(mutex);
            swapchainDeadlines.erase(swapchainKey);
            for (auto it = presentDeadlines.begin(); it != presentDeadlines.end();) {
                if (it->swapchainKey == swapchainKey) it = presentDeadlines.erase(it);
                else ++it;
            }
            for (auto it = deferred.begin(); it != deferred.end();) {
                if (it->swapchainKey == swapchainKey) {
                    if (it->peer && it->peer->connected.load(std::memory_order_relaxed)) {
                        auto& group = readyGroups[it->peer.get()];
                        group.peer = it->peer;
                        group.values.push_back(it->completion);
                    }
                    it = deferred.erase(it);
                } else {
                    ++it;
                }
            }
            hasDeferred.store(!deferred.empty(), std::memory_order_release);
        }
        if (!readyGroups.empty()) sendGroups(readyGroups);
    }

    void dropPeer(int clientFd) {
        const uint64_t peerPrefix = uint64_t(uint32_t(clientFd));
        std::lock_guard<std::mutex> lock(mutex);
        for (auto it = swapchainDeadlines.begin(); it != swapchainDeadlines.end();) {
            if ((it->first >> 8) == peerPrefix) it = swapchainDeadlines.erase(it);
            else ++it;
        }
        for (auto it = presentDeadlines.begin(); it != presentDeadlines.end();) {
            if ((it->swapchainKey >> 8) == peerPrefix) it = presentDeadlines.erase(it);
            else ++it;
        }
        for (auto it = deferred.begin(); it != deferred.end();) {
            if (it->clientFd == clientFd) it = deferred.erase(it);
            else ++it;
        }
        hasDeferred.store(!deferred.empty(), std::memory_order_release);
    }

    int timeoutMs(TimePoint now) {
        std::lock_guard<std::mutex> lock(mutex);
        if (deferred.empty()) return -1;
        if (stopped.load(std::memory_order_relaxed) ||
            activeLimit.load(std::memory_order_relaxed) <= 0) {
            return 0;
        }
        TimePoint earliest = TimePoint::max();
        for (const auto& entry : deferred) {
            if (entry.releaseAfter < earliest) earliest = entry.releaseAfter;
        }
        if (earliest <= now) return 0;
        const int64_t ns = std::chrono::duration_cast<std::chrono::nanoseconds>(earliest - now).count();
        const int64_t ms = (ns + 999999LL) / 1000000LL;
        return static_cast<int>(std::min<int64_t>(std::max<int64_t>(1LL, ms), 50LL));
    }
};

void DisplayX::networkThreadLoop() {
    serverFd = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
    if (serverFd < 0) return;
    sockaddr_un address{};
    address.sun_family = AF_UNIX;
    memcpy(address.sun_path + 1, "displayx", 8);
    const socklen_t addressLength = offsetof(sockaddr_un, sun_path) + 1 + 8;
    if (bind(serverFd, reinterpret_cast<sockaddr*>(&address), addressLength) < 0 || listen(serverFd, 8) < 0) {
        close(serverFd); return;
    }
    epollFd = epoll_create1(EPOLL_CLOEXEC);
    if (epollFd < 0) { close(serverFd); return; }
    epoll_event listener{}; listener.data.fd = serverFd; listener.events = EPOLLIN;
    epoll_ctl(epollFd, EPOLL_CTL_ADD, serverFd, &listener);

    std::unordered_map<int, std::shared_ptr<DisplayXPeer>> peers;
    std::unordered_map<int, CompletionPacer::TimePoint> pausedPeers;
    auto localPacer = pacer;
    auto& swapchains = clientSwapchains;
    auto key = [](int fd, uint8_t id) { return (uint64_t(uint32_t(fd)) << 8) | id; };
    // Called with windowLock held, which also serializes window destruction.
    auto releaseSwapchain = [&](DisplayXSwapchain& swapchain) {
        auto* current = windowManager->getWindow(swapchain.windowId);
        for (const auto& image : swapchain.images) {
            presentRequests.removeDrawable(image.get());
            if (current && current->generation == swapchain.windowGeneration && current->externalContent == image.get())
                current->externalContent = nullptr;
        }
    };
    auto disconnect = [&](int fd) {
        pausedPeers.erase(fd);
        if (localPacer) localPacer->dropPeer(fd);
        const auto peer = peers.find(fd);
        if (peer == peers.end()) return;
        peer->second->connected = false;
        shutdown(fd, SHUT_RDWR);
        epoll_ctl(epollFd, EPOLL_CTL_DEL, fd, nullptr);
        auto lock = windowLock.lock();
        for (auto entry = swapchains.begin(); entry != swapchains.end();) {
            if (entry->second->fd == fd) {
                releaseSwapchain(*entry->second); entry = swapchains.erase(entry);
            } else ++entry;
        }
        // In-flight completion callbacks retain the old FD until they finish.
        peers.erase(peer);
    };

    JNIEnv* networkEnv = cache->getEnv();
    jmethodID getXServerViewMethod = nullptr;
    jclass rendererViewClassGlobal = nullptr;
    jmethodID getFpsLimitMethod = nullptr;
    if (networkEnv && cache->xserverClass) {
        getXServerViewMethod = networkEnv->GetMethodID(
            cache->xserverClass, "getXServerView", "()Lcom/winlator/cmod/widget/XServerRendererView;");
        if (networkEnv->ExceptionCheck()) {
            networkEnv->ExceptionClear();
            getXServerViewMethod = nullptr;
        }
    }
    auto readFpsLimit = [&]() -> int {
        const int overrideLimit = explicitFpsLimit.load(std::memory_order_acquire);
        if (overrideLimit >= 0) return overrideLimit;
        if (!networkEnv || !xServer || !xServer->xserver || !getXServerViewMethod) {
            return 0;
        }
        jobject viewObj = networkEnv->CallObjectMethod(xServer->xserver, getXServerViewMethod);
        if (networkEnv->ExceptionCheck()) {
            networkEnv->ExceptionClear();
            if (viewObj) networkEnv->DeleteLocalRef(viewObj);
            return 0;
        }
        if (!viewObj) return 0;
        // Native threads attached via AttachCurrentThread only see the boot ClassLoader
        // in FindClass; resolve the view class via GetObjectClass(viewObj) instead.
        bool needsClassRefresh = !rendererViewClassGlobal || !getFpsLimitMethod;
        if (!needsClassRefresh) {
            const jboolean sameHierarchy = networkEnv->IsInstanceOf(viewObj, rendererViewClassGlobal);
            if (networkEnv->ExceptionCheck()) {
                networkEnv->ExceptionClear();
                needsClassRefresh = true;
            } else if (!sameHierarchy) {
                needsClassRefresh = true;
            }
        }
        if (needsClassRefresh) {
            if (rendererViewClassGlobal) {
                networkEnv->DeleteGlobalRef(rendererViewClassGlobal);
                rendererViewClassGlobal = nullptr;
            }
            getFpsLimitMethod = nullptr;
            jclass localViewClass = networkEnv->GetObjectClass(viewObj);
            if (networkEnv->ExceptionCheck()) {
                networkEnv->ExceptionClear();
                if (localViewClass) networkEnv->DeleteLocalRef(localViewClass);
                localViewClass = nullptr;
            }
            if (localViewClass) {
                rendererViewClassGlobal = static_cast<jclass>(networkEnv->NewGlobalRef(localViewClass));
                networkEnv->DeleteLocalRef(localViewClass);
                if (networkEnv->ExceptionCheck()) {
                    networkEnv->ExceptionClear();
                    if (rendererViewClassGlobal) {
                        networkEnv->DeleteGlobalRef(rendererViewClassGlobal);
                        rendererViewClassGlobal = nullptr;
                    }
                }
            }
            if (rendererViewClassGlobal) {
                getFpsLimitMethod = networkEnv->GetMethodID(rendererViewClassGlobal, "getFpsLimit", "()I");
                if (networkEnv->ExceptionCheck()) {
                    networkEnv->ExceptionClear();
                    getFpsLimitMethod = nullptr;
                }
            }
        }
        if (!getFpsLimitMethod) {
            networkEnv->DeleteLocalRef(viewObj);
            return 0;
        }
        const jint limit = networkEnv->CallIntMethod(viewObj, getFpsLimitMethod);
        networkEnv->DeleteLocalRef(viewObj);
        if (networkEnv->ExceptionCheck()) {
            networkEnv->ExceptionClear();
            return 0;
        }
        return std::clamp<int>(limit, 0, 1000);
    };
    auto resumePausedPeers = [&](CompletionPacer::TimePoint now, int limit) {
        for (auto it = pausedPeers.begin(); it != pausedPeers.end();) {
            if (limit <= 0 || now >= it->second) {
                if (peers.count(it->first)) {
                    epoll_event ev{};
                    ev.data.fd = it->first;
                    ev.events = EPOLLIN;
                    epoll_ctl(epollFd, EPOLL_CTL_MOD, it->first, &ev);
                }
                it = pausedPeers.erase(it);
            } else {
                ++it;
            }
        }
    };

    epoll_event stopEvent{}; stopEvent.data.fd = stopFd; stopEvent.events = EPOLLIN;
    epoll_ctl(epollFd, EPOLL_CTL_ADD, stopFd, &stopEvent);
    if (localPacer && localPacer->wakeFd >= 0) {
        epoll_event wakeEvent{}; wakeEvent.data.fd = localPacer->wakeFd; wakeEvent.events = EPOLLIN;
        epoll_ctl(epollFd, EPOLL_CTL_ADD, localPacer->wakeFd, &wakeEvent);
    }
    std::array<epoll_event, 64> events{};
    while (!stopped) {
        if ((localPacer && localPacer->hasDeferred.load(std::memory_order_acquire)) || !pausedPeers.empty()) {
            const int liveLimit = readFpsLimit();
            if (localPacer) {
                localPacer->syncLimit(liveLimit);
                localPacer->flushDue();
            }
            resumePausedPeers(CompletionPacer::Clock::now(), liveLimit);
        }
        const auto nowBeforeWait = CompletionPacer::Clock::now();
        int timeoutMs = localPacer ? localPacer->timeoutMs(nowBeforeWait) : -1;
        if (!pausedPeers.empty()) {
            auto earliest = CompletionPacer::TimePoint::max();
            for (const auto& entry : pausedPeers) {
                if (entry.second < earliest) earliest = entry.second;
            }
            int pausedMs = 0;
            if (earliest > nowBeforeWait) {
                const int64_t ns = std::chrono::duration_cast<std::chrono::nanoseconds>(earliest - nowBeforeWait).count();
                const int64_t ms = (ns + 999999LL) / 1000000LL;
                pausedMs = static_cast<int>(std::min<int64_t>(std::max<int64_t>(1LL, ms), 50LL));
            }
            timeoutMs = timeoutMs < 0 ? pausedMs : std::min(timeoutMs, pausedMs);
        }
        const int count = epoll_wait(epollFd, events.data(), events.size(), timeoutMs);
        if (count < 0) { if (errno == EINTR) continue; break; }
        if (stopped) break;
        for (int i = 0; i < count; ++i) {
            const int fd = events[i].data.fd;
            if (fd == stopFd) { uint64_t value; const ssize_t ignored = read(stopFd, &value, sizeof(value)); (void)ignored; continue; }
            if (localPacer && fd == localPacer->wakeFd) {
                uint64_t value;
                const ssize_t ignored = read(localPacer->wakeFd, &value, sizeof(value));
                (void)ignored;
                const int liveLimit = readFpsLimit();
                localPacer->syncLimit(liveLimit);
                localPacer->flushDue();
                resumePausedPeers(CompletionPacer::Clock::now(), liveLimit);
                continue;
            }
            if (fd == serverFd) {
                const int client = accept4(serverFd, nullptr, nullptr, SOCK_CLOEXEC);
                if (client >= 0) {
                    timeval timeout{2, 0};
                    setsockopt(client, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
                    peers[client] = std::make_shared<DisplayXPeer>(client);
                    epoll_event event{}; event.data.fd = client; event.events = EPOLLIN;
                    if (epoll_ctl(epollFd, EPOLL_CTL_ADD, client, &event) < 0) peers.erase(client);
                }
                continue;
            }
            if (events[i].events & (EPOLLERR | EPOLLHUP)) { disconnect(fd); continue; }
            if (!(events[i].events & EPOLLIN) || !peers.count(fd)) continue;
            displayx_wire::Packet packet;
            if (!displayx_wire::receive(fd, packet)) { disconnect(fd); continue; }
            const auto request = packet.get<uint32_t>(0);
            switch (request) {
            case displayx_wire::Create: {
                if (packet.size != 25 || packet.fence >= 0) { disconnect(fd); break; }
                const uint8_t id = packet.get<uint8_t>(4);
                const uint32_t imageCount = packet.get<uint32_t>(5), windowId = packet.get<uint32_t>(9);
                const uint32_t presentMode = packet.get<uint32_t>(13), format = packet.get<uint32_t>(17);
                const uint32_t colorSpace = packet.get<uint32_t>(21);
                uint32_t width, height; uint64_t generation;
                {
                    auto lock = windowLock.lock();
                    auto* window = windowManager->getWindow(windowId);
                    if (!window) { lock.unlock(); disconnect(fd); break; }
                    width = window->width; height = window->height; generation = window->generation;
                }
                if (!imageCount || imageCount > 16 || !width || !height || width > 16384 || height > 16384 ||
                    presentMode > 3) { disconnect(fd); break; }
                auto swapchain = std::make_unique<DisplayXSwapchain>();
                swapchain->id = id; swapchain->fd = fd; swapchain->windowId = windowId;
                swapchain->colorSpace = colorSpace; swapchain->width = width; swapchain->height = height; swapchain->format = format;
                swapchain->imageCount = imageCount; swapchain->presentMode = presentMode;
                bool valid = true;
                for (uint32_t index = 0; index < imageCount; ++index) {
                    auto drawable = std::make_unique<Drawable>();
                    drawable->id = -1; drawable->width = width; drawable->height = height;
                    drawable->isDirectContent = false; drawable->isDisplayX = true;
                    drawable->drawableObj = nullptr; drawable->sync_fence = -1;
                    if (AHardwareBuffer_recvHandleFromUnixSocket(fd, &drawable->ahb) != 0 || !drawable->ahb) {
                        valid = false; break;
                    }
                    AHardwareBuffer_Desc description{}; AHardwareBuffer_describe(drawable->ahb, &description);
                    drawable->stride = description.stride; drawable->format = description.format;
                    swapchain->images.push_back(std::move(drawable));
                }
                if (!valid) { disconnect(fd); break; }
                // Importing handles may block; only lock once every handle has arrived.
                bool replaced = false;
                {
                    auto lock = windowLock.lock();
                    auto* window = windowManager->getWindow(windowId);
                    if (!window || window->generation != generation) { lock.unlock(); disconnect(fd); break; }
                    swapchain->window = window;
                    swapchain->windowGeneration = window->generation;
                    const auto previous = swapchains.find(key(fd, id));
                    if (previous != swapchains.end()) {
                        releaseSwapchain(*previous->second);
                        replaced = true;
                    }
                    if (window->parent) window->parent->surface = window;
                    swapchains[key(fd, id)] = std::move(swapchain);
                }
                if (replaced && localPacer) localPacer->dropSwapchain(key(fd, id));
                break;
            }
            case displayx_wire::Present: {
                if (packet.size != 17) { disconnect(fd); break; }
                const uint8_t id = packet.get<uint8_t>(4);
                const uint32_t index = packet.get<uint32_t>(5);
                const uint64_t presentId = packet.get<uint64_t>(9);
                const int fence = packet.takeFence();
                const int liveLimit = readFpsLimit();
                bool expectsCompletion = true;
                CompletionPacer::TimePoint releaseAfter{};
                {
                    auto lock = windowLock.lock();
                    const auto found = swapchains.find(key(fd, id));
                    if (found == swapchains.end() || index >= found->second->images.size()) {
                        if (fence >= 0) close(fence);
                        lock.unlock(); disconnect(fd); break;
                    }
                    auto* swapchain = found->second.get();
                    auto* window = windowManager->getWindow(swapchain->windowId);
                    if (!window || window->generation != swapchain->windowGeneration) {
                        if (fence >= 0) close(fence);
                        lock.unlock(); disconnect(fd); break;
                    }
                    const uint32_t presentMode = swapchain->presentMode;
                    expectsCompletion = !(presentId == UINT64_MAX && presentMode != VK_PRESENT_MODE_FIFO_KHR);
                    if (localPacer) {
                        releaseAfter = localPacer->schedulePresent(key(fd, id), presentId, index, expectsCompletion, liveLimit);
                    }
                    auto* drawable = swapchain->images[index].get();
                    window->externalContent = drawable;
                    auto pending = std::make_unique<PresentRequest>();
                    pending->drawable = drawable; pending->window = window; pending->sync_fence = fence;
                    pending->presentId = presentId; pending->imageIndex = index; pending->swapchainId = id;
                    pending->colorSpace = swapchain->colorSpace; pending->presentMode = presentMode; pending->clientFd = fd; pending->peer = peers.at(fd);
                    pending->hdr = swapchain->hdr; pending->hasHdr = swapchain->hasHdr;
                    presentRequests.push(std::move(pending), presentMode != VK_PRESENT_MODE_FIFO_KHR);
                    if (xServer->isShowFPS.load(std::memory_order_relaxed))
                        networkEnv->CallVoidMethod(xServer->xserverDisplayActivity, cache->updateFrameRating, window->windowObj);
                    if (!presentRR || presentMode == VK_PRESENT_MODE_FIFO_KHR) windowLock.notify();
                }
                if (liveLimit <= 0) {
                    if (localPacer) localPacer->flushDue();
                    resumePausedPeers(CompletionPacer::Clock::now(), liveLimit);
                } else if (!expectsCompletion && releaseAfter != CompletionPacer::TimePoint{} &&
                           CompletionPacer::Clock::now() < releaseAfter) {
                    // Mask EPOLLIN on fire-and-forget peer until deadline while keeping EPOLLERR/EPOLLHUP active.
                    epoll_event ev{};
                    ev.data.fd = fd;
                    ev.events = 0;
                    if (epoll_ctl(epollFd, EPOLL_CTL_MOD, fd, &ev) == 0) {
                        pausedPeers[fd] = releaseAfter;
                    }
                }
                break;
            }
            case displayx_wire::Hdr: {
                if (packet.size != 53 || packet.fence >= 0) { disconnect(fd); break; }
                const uint8_t id = packet.get<uint8_t>(4);
                std::array<float, 12> metadata{};
                bool valid = true;
                for (size_t i = 0; i < metadata.size(); ++i) {
                    metadata[i] = packet.get<float>(5 + i * 4);
                    valid &= std::isfinite(metadata[i]);
                }
                if (!valid) { disconnect(fd); break; }
                auto lock = windowLock.lock();
                const auto found = swapchains.find(key(fd, id));
                if (found != swapchains.end()) {
                    found->second->hdr = metadata; found->second->hasHdr = true;
                }
                break;
            }
            case displayx_wire::Destroy: {
                if (packet.size != 5 || packet.fence >= 0) { disconnect(fd); break; }
                const uint8_t id = packet.get<uint8_t>(4);
                {
                    auto lock = windowLock.lock();
                    const auto found = swapchains.find(key(fd, id));
                    if (found != swapchains.end()) { releaseSwapchain(*found->second); swapchains.erase(found); }
                }
                if (localPacer) localPacer->dropSwapchain(key(fd, id));
                break;
            }
            default:
                disconnect(fd); break;
            }
        }
    }
    pausedPeers.clear();
    for (auto& entry : peers) { entry.second->connected = false; shutdown(entry.first, SHUT_RDWR); }
    {
        auto lock = windowLock.lock();
        for (auto& entry : swapchains) releaseSwapchain(*entry.second);
        swapchains.clear(); peers.clear();
    }
    if (localPacer) localPacer->flushDue(true);
    if (rendererViewClassGlobal && networkEnv) networkEnv->DeleteGlobalRef(rendererViewClassGlobal);
    close(epollFd); close(serverFd); epollFd = serverFd = -1; cache->detachEnv(networkEnv);
}



void DisplayX::windowThreadLoop() {
    bool restoreState = false;
    int64_t hintTarget = 0;
    while (true) {
        auto lock = windowLock.lock();
        windowLock.wait(lock, [&] {
            return stopped || state != State::NONE ||
                (hasSurface && surfaceChanged && !paused &&
                 (!windowQueue.empty() || (presentRR && !presentRequests.hasFifo() ? requestUpdate && !presentRequests.empty() : !presentRequests.empty())));
        });
        if (stopped) break;
        const int64_t workStart = getCurrentTimeNanos();
        auto currState = state;
        state = State::NONE;
        if (currState == State::PAUSE) paused = true;
        if (currState == State::RESUME) { paused = false; restoreState = true; }
        if (currState == State::CREATE_SURFACE) { createRootWindowControl(); hasSurface = true; restoreState = true; }
        if (currState == State::CHANGE_SURFACE) { resizeRootWindow(); surfaceChanged = true; }
        if (currState == State::DESTROY_SURFACE) {
            hasSurface = false; surfaceChanged = false;
            destroyRootCursorControl();
            destroyRootWindowControl();
        }
        if (hasSurface && restoreState) { restoreControlState(); restoreState = false; }
        windowLock.notify();
        bool changed = currState != State::NONE;
        if (hasSurface && surfaceChanged && !paused && !windowQueue.empty()) {
            auto func = std::move(windowQueue.front()); windowQueue.pop();
            func(); changed = true;
        }
        const bool paced = presentRR && !presentRequests.hasFifo();
        auto requests = hasSurface && surfaceChanged && !paused && (!paced || requestUpdate)
            ? (paced ? presentRequests.buildWindowTree() : presentRequests.getLast())
            : std::deque<std::unique_ptr<PresentRequest>>{};
        if (paced) requestUpdate = false;
        if (!changed && requests.empty()) continue;
        if (vsyncId > -1 && pfnASurfaceTransactionSetFrameTimeline)
            pfnASurfaceTransactionSetFrameTimeline(windowTransaction, vsyncId);
        if (perfMode && isPerformanceHintAPIAvailable()) {
            const double hz = std::isfinite(xServer->refreshRate) ? std::clamp(double(xServer->refreshRate), 24., 1000.) : 60.;
            const int64_t target = int64_t(1000000000. / hz);
            if (!performanceHintSession) {
                performanceHintManager = pfnAPerformanceHintGetManager();
                const int32_t tid = gettid();
                if (performanceHintManager) performanceHintSession = pfnAPerformanceHintCreateSession(performanceHintManager, &tid, 1, target);
            } else if (target != hintTarget) pfnAPerformanceHintUpdateTargetWorkDuration(performanceHintSession, target);
            hintTarget = target;
        } else if (performanceHintSession) {
            pfnAPerformanceHintCloseSession(performanceHintSession); performanceHintSession = nullptr;
        }
        auto complete = std::make_unique<OnCompleteContext>();
        complete->pacer = pacer;
        while (!requests.empty()) {
            auto request = std::move(requests.front()); requests.pop_front();
            auto* window = request->window;
            auto* drawable = request->drawable;
            if (!window || !window->control || !drawable) {
                if (request->sync_fence >= 0) close(request->sync_fence);
                continue;
            }
            if (!window->enabled) {
                pfnASurfaceTransactionSetBuffer(windowTransaction, window->control, nullptr, request->sync_fence);
            } else {
                const uint32_t colorSpace = request->colorSpace;
                if (pfnASurfaceTransactionSetBufferDataSpace && window->displayXColorSpace != colorSpace) {
                    const auto space = colorSpace == UINT32_MAX ? ADATASPACE_UNKNOWN : colorSpaceToADataSpace(request->colorSpace);
                    pfnASurfaceTransactionSetBufferDataSpace(windowTransaction, window->control, space);
                    window->displayXColorSpace = colorSpace;
                }
                if (request->hasHdr && (!window->displayXHasHdr || window->displayXHdr != request->hdr)) {
                    AHdrMetadata_smpte2086 smpte{}; AHdrMetadata_cta861_3 cta{};
                    static_assert(sizeof(smpte) == 10 * sizeof(float) && sizeof(cta) == 2 * sizeof(float));
                    memcpy(&smpte, request->hdr.data(), sizeof(smpte)); memcpy(&cta, request->hdr.data() + 10, sizeof(cta));
                    if (pfnASurfaceTransactionSetHdrMetadataSmpte2086) pfnASurfaceTransactionSetHdrMetadataSmpte2086(windowTransaction, window->control, &smpte);
                    if (pfnASurfaceTransactionSetHdrMetadataCta8613) pfnASurfaceTransactionSetHdrMetadataCta8613(windowTransaction, window->control, &cta);
                    window->displayXHdr = request->hdr; window->displayXHasHdr = true;
                }
                auto* buffer = (effectComposer->isSuitableForColorSwap(drawable) &&
                                drawable->composerTexture && drawable->composerTexture->dstBuffer)
                    ? drawable->composerTexture->dstBuffer : drawable->ahb;
                pfnASurfaceTransactionSetBuffer(windowTransaction, window->control, buffer, request->sync_fence);
                if (request->clientFd >= 0 && pfnASurfaceTransactionSetEnableBackPressure) {
                    const bool fifo = request->presentMode == VK_PRESENT_MODE_FIFO_KHR;
                    if (window->backPressureEnabled != fifo) {
                        pfnASurfaceTransactionSetEnableBackPressure(windowTransaction, window->control, fifo);
                        window->backPressureEnabled = fifo;
                    }
                }
            }
            if (drawable->isDisplayX && request->clientFd >= 0) complete->requests.push_back(std::move(request));
        }
        if (!complete->requests.empty()) pfnASurfaceTransactionSetOnComplete(windowTransaction, complete.release(), DisplayX::onCompleteCallback);
        pfnASurfaceTransactionApply(windowTransaction);
        const int64_t work = getCurrentTimeNanos() - workStart;
        lock.unlock();
        if (performanceHintSession) pfnAPerformanceHintReportActualWorkDuration(performanceHintSession, std::max<int64_t>(1, work));
    }
    if (performanceHintSession) pfnAPerformanceHintCloseSession(performanceHintSession);
    performanceHintSession = nullptr; performanceHintManager = nullptr;
}

void DisplayX::onCompleteCallback(void *context, ASurfaceTransactionStats *) {
    std::unique_ptr<OnCompleteContext> complete(static_cast<OnCompleteContext*>(context));
    if (complete->pacer) {
        complete->pacer->enqueueOrSend(complete->requests);
        return;
    }
    struct Group { std::shared_ptr<DisplayXPeer> peer; std::vector<displayx_wire::Completion> values; };
    std::unordered_map<DisplayXPeer*, Group> groups;
    for (const auto& request : complete->requests) {
        if (!request->peer || (request->presentId == UINT64_MAX && request->presentMode != 2)) continue;
        auto& group = groups[request->peer.get()];
        group.peer = request->peer;
        group.values.push_back({request->swapchainId, request->presentId, request->imageIndex});
    }
    for (const auto& [key, group] : groups) {
        auto packet = displayx_wire::completion(group.values);
        std::lock_guard lock(group.peer->outputLock);
        if (group.peer->connected && !displayx_wire::sendPacket(group.peer->fd, packet)) {
            group.peer->connected = false;
            shutdown(group.peer->fd, SHUT_RDWR);
        }
    }
}

void DisplayX::cursorThreadLoop() {
    JNIEnv* env = cache->getEnv();
    
    while(true) {
        std::function<void()> func = nullptr;
        bool updateCursor = false;

        auto lock = cursorLock.lock();

        cursorLock.wait(lock, [&]{
            return stopped || ((cursorUpdate || !cursorQueue.empty()) && hasSurface && surfaceChanged && !paused);
        });
        
        if (stopped) {
            printf("Stopping cursorThread");
            cache->detachEnv(env);
            break;
        }
        

        if (!cursorQueue.empty()) {
            func = cursorQueue.front();
            cursorQueue.pop();
        }

        if (cursorUpdate) {
            updateCursor = true;
            cursorUpdate = false;
        }

        lock.unlock();
        auto windows = windowLock.lock();
        if (!hasSurface || !surfaceChanged || paused) {
            auto pending = cursorLock.lock();
            if (func) cursorQueue.push(std::move(func));
            cursorUpdate = cursorUpdate || updateCursor;
            continue;
        }
        if (!cursorManager->control) createRootCursorControl();
        if (!cursorManager->control) continue;
        if (func) func();
        if (updateCursor) {
            if (!cursorManager->control) continue;
            Window* pointWindow = nullptr;
            if (xServer && xServer->inputDeviceManager != nullptr) {
                jobject pointWindowObj = env->CallObjectMethod(xServer->inputDeviceManager, cache->getPointWindow);
                if (pointWindowObj != nullptr) {
                    jint id = env->GetIntField(pointWindowObj, cache->windowID);
                    env->DeleteLocalRef(pointWindowObj);
                    pointWindow = windowManager->getWindow(id);
                }
            }
            auto rootWindow = windowManager->getRootWindow();
            if (!rootWindow || rootWindow->width <= 0 || rootWindow->height <= 0) {
                continue;
            }
            auto cursor = (pointWindow != nullptr) ? pointWindow->cursor : nullptr;
            auto rootCursor = cursorManager->getRootCursor();
            int x = std::clamp(cursorManager->pointer.posX, 0, rootWindow->width - 1);
            int y = std::clamp(cursorManager->pointer.posY, 0, rootWindow->height - 1);

            if (cursorVisible || (cursor && cursor->visible)) {
                if (pfnASurfaceTransactionSetPosition) {
                    pfnASurfaceTransactionSetPosition(cursorTransaction, cursorManager->control, x, y);
                }
                else {
                    auto* cursorImage = (cursor && cursor->image) ? cursor->image.get()
                        : ((rootCursor && rootCursor->image) ? rootCursor->image.get() : nullptr);
                    if (cursorImage != nullptr) {
                        ARect src{};
                        ARect dst = {
                            .left = x,
                            .top = y,
                            .right = x + cursorImage->width,
                            .bottom = y + cursorImage->height
                        };
                        pfnASurfaceTransactionSetGeometry(cursorTransaction, cursorManager->control, src, dst, 0);
                    }
                }
            }
            else {
                pfnASurfaceTransactionSetVisibility(cursorTransaction, cursorManager->control, ASURFACE_TRANSACTION_VISIBILITY_HIDE);
            }
        }
        
        pfnASurfaceTransactionApply(cursorTransaction);
    }
}

void DisplayX::start() {
    stopped = false; paused = false; hasSurface = false; surfaceChanged = false;
    state = State::NONE;
    void* handle = dlopen("libandroid.so", RTLD_NOW);
    int res;

    pfnASurfaceTransactionSetPosition = reinterpret_cast<PFNASURFACETRANSACTIONSETPOSITION>(dlsym(handle,"ASurfaceTransaction_setPosition"));
    pfnASurfaceTransactionSetBuffer = reinterpret_cast<PFNASURFACETRANSACTIONSETBUFFER>(dlsym(handle,"ASurfaceTransaction_setBuffer"));
    pfnASurfaceTransactionSetGeometry = reinterpret_cast<PFNASURFACETRANSACTIONSETGEOMETRY>(dlsym(handle,"ASurfaceTransaction_setGeometry"));
    pfnASurfaceTransactionSetZOrder = reinterpret_cast<PFNASURFACETRANSACTIONSETZORDER>(dlsym(handle,"ASurfaceTransaction_setZOrder"));
    pfnASurfaceTransactionSetVisibility = reinterpret_cast<PFNASURFACETRANSACTIONSETVISIBILITY>(dlsym(handle,"ASurfaceTransaction_setVisibility"));
    pfnASurfaceTransactionReparent = reinterpret_cast<PFNASURFACETRANSACTIONREPARENT>(dlsym(handle,"ASurfaceTransaction_reparent"));
    pfnASurfaceTransactionSetOnComplete = reinterpret_cast<PFNASURFACETRANSACTIONSETONCOMPLETE>(dlsym(handle,"ASurfaceTransaction_setOnComplete"));
    pfnASurfaceTransactionSetEnableBackPressure = reinterpret_cast<PFNASURFACETRANSACTIONSETENABLEBACKPRESSURE>(dlsym(handle,"ASurfaceTransaction_setEnableBackPressure"));
    pfnASurfaceTransactionSetBufferAlpha = reinterpret_cast<PFNASURFACETRANSACTIONSETBUFFERALPHA>(dlsym(handle, "ASurfaceTransaction_setBufferAlpha"));
    pfnASurfaceTransactionSetBufferDataSpace = reinterpret_cast<PFNASURFACETRANSACTIONSETBUFFERDATASPACE>(dlsym(handle, "ASurfaceTransaction_setBufferDataSpace"));
    pfnASurfaceTransactionSetHdrMetadataSmpte2086 = reinterpret_cast<PFNASURFACETRANSACTIONSETHDRMETADATA_SMPTE2086>(dlsym(handle, "ASurfaceTransaction_setHdrMetadata_smpte2086"));
    pfnASurfaceTransactionSetHdrMetadataCta8613 = reinterpret_cast<PFNASURFACETRANSACTIONSETHDRMETADATA_CTA861_3>(dlsym(handle, "ASurfaceTransaction_setHdrMetadata_cta861_3"));
    pfnASurfaceTransactionSetBufferTransparency = reinterpret_cast<PFNASURFACETRANSACTIONSETBUFFERTRANSPARENCY>(dlsym(handle, "ASurfaceTransaction_setBufferTransparency"));
    pfnASurfaceTransactionStatsGetPresentFenceFd = reinterpret_cast<PFNASURFACETRANSACTIONSTATSGETPRESENTFENCEFD>(dlsym(handle, "ASurfaceTransactionStats_getPresentFenceFd"));
    pfnASurfaceTransactionSetFrameTimeline = reinterpret_cast<PFNASURFACETRANSACTIONSETFRAMETIMELINE>(dlsym(handle, "ASurfaceTransaction_setFrameTimeline"));

    pfnASurfaceTransactionCreate = reinterpret_cast<PFNASURFACETRANSACTIONCREATE>(dlsym(handle,"ASurfaceTransaction_create"));
    pfnASurfaceTransactionDelete = reinterpret_cast<PFNASURFACETRANSACTIONDELETE>(dlsym(handle,"ASurfaceTransaction_delete"));
    pfnASurfaceTransactionApply = reinterpret_cast<PFNASURFACETRANSACTIONAPPLY>(dlsym(handle,"ASurfaceTransaction_apply"));

    pfnASurfaceControlAcquire = reinterpret_cast<PFNASURFACECONTROLACQUIRE>(dlsym(handle,"ASurfaceControl_acquire"));
    pfnASurfaceControlRelease = reinterpret_cast<PFNASURFACECONTROLRELEASE>(dlsym(handle,"ASurfaceControl_release"));
    pfnASurfaceControlCreate = reinterpret_cast<PFNASURFACECONTROLCREATE>(dlsym(handle,"ASurfaceControl_create"));
    pfnASurfaceControlCreateFromWindow = reinterpret_cast<PFNASURFACECONTROLCREATEFROMWINDOW>(dlsym(handle,"ASurfaceControl_createFromWindow"));

    pfnAChoreographerGetInstance = reinterpret_cast<PFNACHOREOGRAPHERGETINSTANCE>(dlsym(handle,"AChoreographer_getInstance"));
    pfnAChoreographerPostFrameCallback64 = reinterpret_cast<PFNACHOREOGRAPHERPOSTFRAMECALLBACK64>(dlsym(handle,"AChoreographer_postFrameCallback64"));
    pfnAChoreographerPostVsyncCallback = reinterpret_cast<PFNACHOREOGRAPHERPOSTVSYNCCALLBACK>(dlsym(handle, "AChoreographer_postVsyncCallback"));
    pfnAChoreographerGetFrameTimelineVsyncId = reinterpret_cast<PFNACHOREOGRAPHERGETFRAMETIMELINEVSYNCID>(dlsym(handle, "AChoreographerFrameCallbackData_getFrameTimelineVsyncId"));
    pfnAChoreographerGetPreferredTimelineIndex = reinterpret_cast<PFNACHOREOGRAPHERGETPREFERREDTIMELINEINDEX>(dlsym(handle, "AChoreographerFrameCallbackData_getPreferredFrameTimelineIndex"));
    
    pfnAPerformanceHintGetManager = reinterpret_cast<PFNAPERFORMANCEHINTGETMANAGER>(dlsym(handle, "APerformanceHint_getManager"));
    pfnAPerformanceHintCreateSession = reinterpret_cast<PFNAPERFORMANCEHINTCREATESESSION>(dlsym(handle, "APerformanceHint_createSession"));
    pfnAPerformanceHintReportActualWorkDuration = reinterpret_cast<PFNAPERFORMANCEHINTREPORTACTUALWORKDURATION>(dlsym(handle, "APerformanceHint_reportActualWorkDuration"));
    pfnAPerformanceHintUpdateTargetWorkDuration = reinterpret_cast<PFNAPERFORMANCEHINTUPDATETARGETWORKDURATION>(dlsym(handle, "APerformanceHint_updateTargetWorkDuration"));
    pfnAPerformanceHintCloseSession = reinterpret_cast<PFNAPERFORMANCEHINTCLOSESESSION>(dlsym(handle, "APerformanceHint_closeSession"));
        
    windowTransaction = pfnASurfaceTransactionCreate();
    cursorTransaction = pfnASurfaceTransactionCreate();

    stopFd = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
    pacer = std::make_shared<CompletionPacer>();
    windowThread = std::thread(&DisplayX::windowThreadLoop, this);
    networkThread = std::thread(&DisplayX::networkThreadLoop, this);
    cursorThread = std::thread(&DisplayX::cursorThreadLoop, this);
   
    this->choreographer = pfnAChoreographerGetInstance();
    
    auto* callback = new FrameCallback{this, ++frameGeneration};
    if (pfnAChoreographerPostVsyncCallback && pfnAChoreographerGetPreferredTimelineIndex &&
        pfnAChoreographerGetFrameTimelineVsyncId && pfnASurfaceTransactionSetFrameTimeline)
        pfnAChoreographerPostVsyncCallback(this->choreographer, DisplayX::onVsyncCallback, callback);
    else     
        pfnAChoreographerPostFrameCallback64(this->choreographer, DisplayX::onFrameCallback64, callback);
}

void DisplayX::stop() {
    std::shared_ptr<CompletionPacer> activePacer;
    {
        auto wlock = windowLock.lock();
        auto clock = cursorLock.lock();
        stopped = true;
        ++frameGeneration;
        activePacer = pacer;
    }
    if (activePacer) activePacer->stop();
    const uint64_t value = 1;
    if (stopFd >= 0) {
        const ssize_t ignored = write(stopFd, &value, sizeof(value));
        (void)ignored;
    }
    windowLock.notify(); cursorLock.notify();
    if (windowThread.joinable()) windowThread.join();
    if (cursorThread.joinable()) cursorThread.join();
    if (networkThread.joinable()) networkThread.join();
    if (activePacer) activePacer->flushDue(true);
    {
        auto wlock = windowLock.lock();
        pacer.reset();
    }
    if (stopFd >= 0) close(stopFd);
    stopFd = -1;
    presentRequests.clear();
    while (!windowQueue.empty()) windowQueue.pop();
    while (!cursorQueue.empty()) cursorQueue.pop();
    destroyRootCursorControl();
    destroyRootWindowControl();
    if (windowTransaction && pfnASurfaceTransactionDelete) {
        pfnASurfaceTransactionDelete(windowTransaction);
        windowTransaction = nullptr;
    }
    if (cursorTransaction && pfnASurfaceTransactionDelete) {
        pfnASurfaceTransactionDelete(cursorTransaction);
        cursorTransaction = nullptr;
    }
}

void DisplayX::pause() {
    auto lock = windowLock.lock();
    if (stopped) return;
    state = State::PAUSE;
    windowLock.notify();
    windowLock.wait(lock, [&]{ return state == State::NONE || stopped; });
}

void DisplayX::resume() {
    auto lock = windowLock.lock();
    if (stopped) return;
    state = State::RESUME;
    windowLock.notify();
    windowLock.wait(lock, [&]{ return state == State::NONE || stopped; });
}

void DisplayX::createSurface(ANativeWindow *window) {
    auto lock = windowLock.lock();
    if (stopped) {
        if (window) ANativeWindow_release(window);
        return;
    }
    if (this->native_window && this->native_window != window) {
        ANativeWindow_release(this->native_window);
    }
    this->native_window = window;
    state = State::CREATE_SURFACE;
    windowLock.notify();
    windowLock.wait(lock, [&]{ return state == State::NONE || stopped; });
}

void DisplayX::changeSurface(int width, int height) {
    auto lock = windowLock.lock();
    if (stopped) return;
    this->surfaceWidth = width;
    this->surfaceHeight = height;
    state = State::CHANGE_SURFACE;
    windowLock.notify();
    windowLock.wait(lock, [&]{ return state == State::NONE || stopped; });
}

void DisplayX::destroySurface() {
    auto lock = windowLock.lock();
    if (stopped) {
        if (this->native_window) {
            ANativeWindow_release(this->native_window);
            this->native_window = nullptr;
        }
        return;
    }
    state = State::DESTROY_SURFACE;
    windowLock.notify();
    windowLock.wait(lock, [&]{ return state == State::NONE || stopped; });
}

void DisplayX::queueWindowEvent(std::function<void()> func) {
    auto lock = windowLock.lock();
    windowQueue.push(func);
    windowLock.notify();
}

void DisplayX::requestWindowUpdate(Window *window) {
    auto lock = windowLock.lock();
    
    if (!window || window->isHidden())
        return;

    auto drawable = window->drawable.get();
    
    if (effectComposer->isSuitableForColorSwap(drawable))
        effectComposer->apply(drawable);
        
    auto presentRequest = std::make_unique<PresentRequest>();
    presentRequest->drawable = window->hasExternalContents() ? window->externalContent : drawable;
    presentRequest->sync_fence = -1;
    presentRequest->presentId = UINT64_MAX;
    presentRequest->clientFd = -1;
    presentRequest->window = window;
    presentRequest->swapchainId = -1;
    presentRequest->presentMode = -1;
    presentRequest->colorSpace = UINT32_MAX;
    presentRequest->imageIndex = UINT32_MAX;
    
    presentRequests.push(std::move(presentRequest), true);
    if (!presentRR)
        windowLock.notify();
}

void DisplayX::queueCursorEvent(std::function<void()> func) {
    auto lock = cursorLock.lock();
    cursorQueue.push(func);
    cursorLock.notify();
}

void DisplayX::requestCursorUpdate() {
    if (!cursorVisible)
        return;

    this->cursorUpdate = true;
}

void DisplayX::createWindowControl(Window *window) {
    auto lock = windowLock.lock();
    createWindowControlLocked(window);
    if (windowTransaction && pfnASurfaceTransactionApply)
        pfnASurfaceTransactionApply(windowTransaction);
}

void DisplayX::detachDrawable(Window *window, Drawable *drawable) {
    auto lock = windowLock.lock();
    if (drawable) presentRequests.removeDrawable(drawable);
    if (window && window->externalContent == drawable)
        window->externalContent = nullptr;
}

void DisplayX::createWindowControlLocked(Window *window) {
    if (!window || !window->parent || !window->inputOutput || !window->parent->control || window->control)
        return;
        
    window->control = pfnASurfaceControlCreate(window->parent->control, "displayx");
    if (!window->control) return;
    window->displayXColorSpace = UINT32_MAX; window->displayXHasHdr = false; window->backPressureEnabled = false;
    
    pfnASurfaceTransactionSetBufferTransparency(windowTransaction, window->control, ASURFACE_TRANSACTION_TRANSPARENCY_OPAQUE);
    pfnASurfaceTransactionSetZOrder(windowTransaction, window->control, window->z_order);
    pfnASurfaceTransactionSetVisibility(windowTransaction, window->control, ASURFACE_TRANSACTION_VISIBILITY_HIDE);
    
    if (pfnASurfaceTransactionSetPosition) {
        pfnASurfaceTransactionSetPosition(windowTransaction, window->control, window->x, window->y);
    }
    else {
        ARect src{};
        ARect dst = {
            .left = window->x,
            .top = window->y,
            .right = window->x + window->width,
            .bottom = window->y + window->height
        };
        pfnASurfaceTransactionSetGeometry(windowTransaction, window->control, src, dst, 0);
    }  

}

void DisplayX::releaseWindowControls(Window* window) {
    for (auto* child : window->children) releaseWindowControls(child);
    presentRequests.removeWindow(window);
    if (window->drawable && window->drawable->composerTexture)
        effectComposer->destroyComposerTexture(window->drawable.get());
    if (window->control) {
        pfnASurfaceTransactionSetBuffer(windowTransaction, window->control, nullptr, -1);
        pfnASurfaceTransactionReparent(windowTransaction, window->control, nullptr);
        pfnASurfaceControlRelease(window->control);
        window->control = nullptr;
    }
}

void DisplayX::destroyWindow(int id) {
    auto* window = windowManager->getWindow(id);
    if (!window) return;
    releaseWindowControls(window);
    windowManager->deleteWindow(window);
}

void DisplayX::mapWindow(Window *window) {
    if (!window || !window->control)
        return;
    
    pfnASurfaceTransactionSetVisibility(windowTransaction, window->control, ASURFACE_TRANSACTION_VISIBILITY_SHOW);
}

void DisplayX::unmapWindow(Window *window) {
    if (!window || !window->control)
        return;
    
    pfnASurfaceTransactionSetVisibility(windowTransaction, window->control, ASURFACE_TRANSACTION_VISIBILITY_HIDE);
}

void DisplayX::changeGeometry(Window *window, bool resized) {
    if (!window || !window->control)
        return;
    
    if (resized)
        pfnASurfaceTransactionSetBuffer(windowTransaction, window->control, nullptr, -1);
    
    if (pfnASurfaceTransactionSetPosition) {
        pfnASurfaceTransactionSetPosition(windowTransaction, window->control, window->x, window->y);
    }
    else {
        ARect src{};
        ARect dst = {
            .left = window->x,
            .top = window->y,
            .right = window->x + window->width,
            .bottom = window->y + window->height
        };
        pfnASurfaceTransactionSetGeometry(windowTransaction, window->control, src, dst, 0);
    }
}

void DisplayX::changeZOrder(Window *window) {
    if (!window || !window->control)
        return;

    pfnASurfaceTransactionSetZOrder(windowTransaction, window->control, window->z_order);
}

void DisplayX::updateCursor(Cursor *cursor) {
    if (!cursorManager->control)
        return;

    pfnASurfaceTransactionSetBuffer(cursorTransaction, cursorManager->control,
        cursor && cursor->image && (cursor->visible && cursorVisible) ? cursor->image->ahb : nullptr, -1);
}

void DisplayX::createRootCursorControl() {
    int ret;
    
    auto rootCursor = cursorManager->getRootCursor();
    auto rootWindow = windowManager->getRootWindow();
    if (!rootCursor || !rootWindow || !rootWindow->control)
        return;
    
    cursorManager->control = pfnASurfaceControlCreate(rootWindow->control, "displayx");
    if (!cursorManager->control) return;
    pfnASurfaceTransactionSetBufferTransparency(cursorTransaction, cursorManager->control, ASURFACE_TRANSACTION_TRANSPARENCY_TRANSLUCENT);
}

void DisplayX::showCursor() {
    auto rootCursor = cursorManager->getRootCursor();
    if (!rootCursor || !rootCursor->image || !cursorManager->control)
        return;
    
    pfnASurfaceTransactionSetBuffer(cursorTransaction, cursorManager->control, rootCursor->image->ahb, -1);
    pfnASurfaceTransactionSetVisibility(cursorTransaction, cursorManager->control, cursorVisible ? ASURFACE_TRANSACTION_VISIBILITY_SHOW : ASURFACE_TRANSACTION_VISIBILITY_HIDE);
    pfnASurfaceTransactionSetZOrder(cursorTransaction, cursorManager->control, INT32_MAX);
}

void DisplayX::reparentWindow(Window *window, Window *parent) {
    if (!window || !window->control || !parent || !parent->control)
        return;
    
    pfnASurfaceTransactionReparent(windowTransaction, window->control, parent->control);
    if (pfnASurfaceTransactionSetPosition) {
        pfnASurfaceTransactionSetPosition(windowTransaction, window->control, window->x, window->y);
    }
    else {
        ARect src{};
        ARect dst = {
            .left = window->x,
            .top = window->y,
            .right = window->x + window->width,
            .bottom = window->y + window->height
        };
        pfnASurfaceTransactionSetGeometry(windowTransaction, window->control, src, dst, 0);
    }
}

bool DisplayX::isPerformanceHintAPIAvailable() {
    return pfnAPerformanceHintGetManager &&
           pfnAPerformanceHintCreateSession &&
           pfnAPerformanceHintUpdateTargetWorkDuration &&
           pfnAPerformanceHintReportActualWorkDuration &&
           pfnAPerformanceHintCloseSession;
}

void DisplayX::createRootWindowControl() {
    int ret;
    
    auto rootWindow = windowManager->getRootWindow();
    if (!rootWindow)
        return;
    
    rootWindow->control = pfnASurfaceControlCreateFromWindow(this->native_window, "displayx");
    if (!rootWindow->control) return;
    pfnASurfaceTransactionSetBufferTransparency(windowTransaction, rootWindow->control, ASURFACE_TRANSACTION_TRANSPARENCY_OPAQUE);
}

void DisplayX::destroyRootWindowControl() {
    auto rootWindow = windowManager ? windowManager->getRootWindow() : nullptr;
    if (rootWindow && rootWindow->control && pfnASurfaceControlRelease) {
        pfnASurfaceControlRelease(rootWindow->control);
        rootWindow->control = nullptr;
    }
    if (this->native_window) {
        ANativeWindow_release(this->native_window);
        this->native_window = nullptr;
    }
}

void DisplayX::destroyRootCursorControl() {
    if (!cursorManager || !cursorManager->control)
        return;

    if (windowTransaction && pfnASurfaceTransactionSetBuffer)
        pfnASurfaceTransactionSetBuffer(windowTransaction, cursorManager->control, nullptr, -1);
    if (windowTransaction && pfnASurfaceTransactionReparent)
        pfnASurfaceTransactionReparent(windowTransaction, cursorManager->control, nullptr);
    if (pfnASurfaceControlRelease)
        pfnASurfaceControlRelease(cursorManager->control);
    cursorManager->control = nullptr;
}

void DisplayX::resizeRootWindow() {
    auto rootWindow = windowManager->getRootWindow();
    if (!rootWindow || !rootWindow->control || !rootWindow->drawable)
        return;
    
    viewTransformation.update(surfaceWidth, surfaceHeight, rootWindow->width, rootWindow->height);
    
    ARect src{};
    ARect dst{};
    
    if (fullscreen) {
        src.left = viewTransformation.viewOffsetX;
        src.top = viewTransformation.viewOffsetY;
        src.right = viewTransformation.viewOffsetX + viewTransformation.viewWidth;
        src.bottom = viewTransformation.viewOffsetY + viewTransformation.viewHeight;
        
        dst.left = 0;
        dst.top = 0;
        dst.right = surfaceWidth;
        dst.bottom = surfaceHeight;
    }
    else {
        src.left = 0;
        src.top = 0;
        src.right = surfaceWidth;
        src.bottom = surfaceHeight;
        
        dst.left = viewTransformation.viewOffsetX;
        dst.top = viewTransformation.viewOffsetY;
        dst.right = viewTransformation.viewOffsetX + viewTransformation.viewWidth;
        dst.bottom = viewTransformation.viewOffsetY + viewTransformation.viewHeight;
    }
    
    pfnASurfaceTransactionSetGeometry(windowTransaction, rootWindow->control, src, dst, 0);
    pfnASurfaceTransactionSetBuffer(windowTransaction, rootWindow->control, rootWindow->drawable->ahb, -1);
    pfnASurfaceTransactionSetZOrder(windowTransaction, rootWindow->control, rootWindow->z_order);
}

void DisplayX::restoreControlState() {
    const auto& windowTree = windowManager->getWindowTree();
    auto rootWindow = windowManager->getRootWindow();
    if (!rootWindow)
        return;
    
    std::function<void(Window*)> restore = [&](Window* parent) {
        for (auto* window : parent->children) {
            createWindowControlLocked(window);
            if (window->control && parent->control) {
                pfnASurfaceTransactionReparent(windowTransaction, window->control, parent->control);
                pfnASurfaceTransactionSetVisibility(windowTransaction, window->control,
                    window->mapped ? ASURFACE_TRANSACTION_VISIBILITY_SHOW : ASURFACE_TRANSACTION_VISIBILITY_HIDE);
            }
            restore(window);
        }
    };
    restore(rootWindow);
        
    if (cursorManager->control && rootWindow->control) {
        auto lock = cursorLock.lock();
        pfnASurfaceTransactionReparent(cursorTransaction, cursorManager->control, rootWindow->control);
        cursorUpdate = true;
        cursorLock.notify();
    }

    for (auto it = clientSwapchains.begin(); it != clientSwapchains.end(); it++) {
        char buf[32];

        uint32_t requestCode = DisplayXCodes::RESET_STATE;
        memcpy(buf, &requestCode, 4);

        memcpy(buf + 4, &it->second->id, 1);
        send(it->second->fd, buf, 5, MSG_NOSIGNAL | MSG_DONTWAIT);
    }
}

void DisplayX::toggleFullscreen() {
    // Must be called with windowLock already held (queued into windowThreadLoop).
    auto rootWindow = windowManager->getRootWindow();
    if (!rootWindow || !rootWindow->control)
        return;
    
    fullscreen = !fullscreen;
    
    ARect src{};
    ARect dst{};
    
    if (fullscreen) {
        src.left = viewTransformation.viewOffsetX;
        src.top = viewTransformation.viewOffsetY;
        src.right = viewTransformation.viewOffsetX + viewTransformation.viewWidth;
        src.bottom = viewTransformation.viewOffsetY + viewTransformation.viewHeight;
        
        dst.left = 0;
        dst.top = 0;
        dst.right = surfaceWidth;
        dst.bottom = surfaceHeight;
    }
    else {
        src.left = 0;
        src.top = 0;
        src.right = surfaceWidth;
        src.bottom = surfaceHeight;
        
        dst.left = viewTransformation.viewOffsetX;
        dst.top = viewTransformation.viewOffsetY;
        dst.right = viewTransformation.viewOffsetX + viewTransformation.viewWidth;
        dst.bottom = viewTransformation.viewOffsetY + viewTransformation.viewHeight;
    }
    
    pfnASurfaceTransactionSetGeometry(windowTransaction, rootWindow->control, src, dst, 0);
}

void DisplayX::setPerformanceMode(bool perfMode) {
    this->perfMode = perfMode;
}

void DisplayX::setPresentRR(bool presentRR) {
    this->defaultRR = presentRR;
    this->presentRR.store(this->defaultRR.load());
}

void DisplayX::setFpsLimit(int fps) {
    const int bounded = fps < 0 ? -1 : std::clamp(fps, 0, 1000);
    explicitFpsLimit.store(bounded, std::memory_order_release);
    std::shared_ptr<CompletionPacer> activePacer;
    {
        auto lock = windowLock.lock();
        activePacer = pacer;
    }
    if (activePacer) {
        if (bounded >= 0) activePacer->syncLimit(bounded);
        activePacer->wake();
    }
}

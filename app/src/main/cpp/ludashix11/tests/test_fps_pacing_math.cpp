// Standalone C++20 verification of the drift-free producer FPS pacing math
// shared by NativeScreen::AdvanceProducerDeadline (X11 DRI3 + DisplayX+) and
// DisplayX::CompletionPacer::advanceDeadline (legacy DisplayX).
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <deque>
#include <iostream>
#include <limits>
#include <stdexcept>
#include <string>
#include <vector>

namespace {

using Clock = std::chrono::steady_clock;
using TimePoint = Clock::time_point;
using Ns = std::chrono::nanoseconds;

// Exact mirror of NativeScreen::AdvanceProducerDeadline and DisplayX::CompletionPacer::advanceDeadline.
TimePoint AdvanceProducerDeadline(TimePoint& deadline, TimePoint now, int limit) {
    if (limit <= 0) return TimePoint{};
    const auto period = Ns(1000000000LL / limit);
    if (deadline == TimePoint{}) {
        deadline = now + period;
    } else {
        deadline = std::max(deadline + period, now);
    }
    return deadline;
}

void Check(bool cond, const std::string& msg) {
    if (!cond) throw std::runtime_error("FAILED: " + msg);
}

// Simulate an N-buffer producer where each frame takes renderNs(i) to produce,
// submits immediately, and can only begin frame i+N once frame i's releaseAfter passes.
struct SimResult {
    double fps{};
    double avgWaitMs{};
    int64_t totalNs{};
};

SimResult SimulateProducer(int swapchainImages, int limit, int frames,
                           const std::vector<int64_t>& renderTimesNs) {
    TimePoint now{Ns(1000000000LL)}; // arbitrary non-zero epoch
    TimePoint deadline{};
    std::deque<TimePoint> inFlightDeadlines;
    const TimePoint start = now;
    int64_t totalWaitNs = 0;

    for (int i = 0; i < frames; ++i) {
        if (static_cast<int>(inFlightDeadlines.size()) >= swapchainImages) {
            const TimePoint release = inFlightDeadlines.front();
            inFlightDeadlines.pop_front();
            if (release > now) {
                totalWaitNs += std::chrono::duration_cast<Ns>(release - now).count();
                now = release;
            }
        }
        now += Ns(renderTimesNs[static_cast<size_t>(i) % renderTimesNs.size()]);
        const TimePoint releaseAfter = AdvanceProducerDeadline(deadline, now, limit);
        inFlightDeadlines.push_back(releaseAfter);
    }
    // Wait for final frame completion so total time spans all frames cleanly.
    while (!inFlightDeadlines.empty()) {
        const TimePoint release = inFlightDeadlines.front();
        inFlightDeadlines.pop_front();
        if (release > now) {
            totalWaitNs += std::chrono::duration_cast<Ns>(release - now).count();
            now = release;
        }
    }
    const int64_t totalNs = std::chrono::duration_cast<Ns>(now - start).count();
    return {
        static_cast<double>(frames) * 1e9 / static_cast<double>(totalNs),
        static_cast<double>(totalWaitNs) / (static_cast<double>(frames) * 1e6),
        totalNs
    };
}

void TestFirstFrameContract() {
    TimePoint deadline{};
    const TimePoint t0{Ns(5000000000LL)};
    const TimePoint first = AdvanceProducerDeadline(deadline, t0, 30);
    const int64_t deltaNs = std::chrono::duration_cast<Ns>(first - t0).count();
    Check(deltaNs == 1000000000LL / 30, "first frame must anchor to now + period (test_fps_limit contract)");
    // Unpaced returns zero time_point.
    TimePoint disabled{};
    Check(AdvanceProducerDeadline(disabled, t0, 0) == TimePoint{}, "limit=0 must return empty time_point");
    Check(AdvanceProducerDeadline(disabled, t0, -5) == TimePoint{}, "limit<0 must return empty time_point");
}

void TestN1FastRenderHitsTargetFps() {
    // N=1 (WRAPPER_MAX_IMAGE_COUNT=1), 10ms render @ 60 FPS -> ~60 FPS (not 37 FPS).
    const auto r = SimulateProducer(1, 60, 240, {10000000LL});
    Check(std::abs(r.fps - 60.0) < 0.5, "N=1 fast render expected ~60 FPS, got " + std::to_string(r.fps));
}

void TestN1SlowRenderNoHalving() {
    // N=1, 22ms render (45.45 FPS) @ 60 FPS limit -> must stay ~45.45 FPS, NOT halve to 25.8 FPS!
    const auto r = SimulateProducer(1, 60, 120, {22000000LL});
    const double expected = 1e9 / 22000000.0;
    Check(std::abs(r.fps - expected) < 0.5, "N=1 slow render expected ~45.45 FPS, got " + std::to_string(r.fps));
    Check(r.avgWaitMs < 0.3, "N=1 slow render should incur near-zero limiter wait after frame 0, got " + std::to_string(r.avgWaitMs) + "ms");
}

void TestN1SelfPacedDxvk() {
    // N=1, DXVK already pacing at 60 FPS (16.666666ms) @ 60 FPS limit -> exact 60 FPS, ~0ms wait.
    const auto r = SimulateProducer(1, 60, 240, {16666666LL});
    Check(std::abs(r.fps - 60.0) < 0.3, "N=1 self-paced DXVK expected ~60 FPS, got " + std::to_string(r.fps));
    Check(r.avgWaitMs < 0.2, "N=1 self-paced DXVK should not double-sleep, got " + std::to_string(r.avgWaitMs) + "ms");
}

void TestN2ParallelDxvkJitterNoBeatFrequency() {
    // N=2, DXVK pacing around 16.667ms with realistic +/- 2ms jitter (zero-mean) @ 60 FPS limit.
    // Old formula (max(deadline, now) + period) suffered upward ratchet drift and beat-frequency stutter.
    const std::vector<int64_t> jittered = {
        14666666LL, 18666666LL, 15166666LL, 18166666LL,
        16166666LL, 17166666LL, 14966666LL, 18366666LL
    };
    const auto r = SimulateProducer(2, 60, 400, jittered);
    Check(std::abs(r.fps - 60.0) < 0.3, "N=2 DXVK jitter expected ~60 FPS without beat drift, got " + std::to_string(r.fps));
}

void TestN3Unbounded800FpsBurstCapped() {
    // N=3, unbounded 800 FPS producer (1.25ms/frame) @ 60 FPS limit -> exact 60 FPS cap.
    const auto r = SimulateProducer(3, 60, 300, {1250000LL});
    Check(std::abs(r.fps - 60.0) < 0.5, "N=3 800 FPS burst expected ~60 FPS cap, got " + std::to_string(r.fps));
}

void TestPauseResumeNoBurstCreditAccumulation() {
    TimePoint deadline{};
    TimePoint now{Ns(1000000000LL)};
    const int limit = 60;
    const int64_t periodNs = 1000000000LL / limit;

    // Run 10 frames normally.
    for (int i = 0; i < 10; ++i) {
        AdvanceProducerDeadline(deadline, now, limit);
        now += Ns(periodNs);
    }
    // Simulate a 5-second pause (loading screen / app background).
    now += Ns(5000000000LL);
    const TimePoint resumedFirst = AdvanceProducerDeadline(deadline, now, limit);
    Check(resumedFirst == now, "first frame after 5s pause must release immediately at now");
    // Subsequent rapid burst must NOT burst at 800 FPS using 5s of banked credits;
    // frame k after resume must be scheduled at now + k*period!
    const TimePoint burstStart = now;
    for (int k = 1; k <= 10; ++k) {
        now += Ns(1000000LL); // 1ms rapid submit
        const TimePoint d = AdvanceProducerDeadline(deadline, now, limit);
        const int64_t expectedNs = std::chrono::duration_cast<Ns>(burstStart.time_since_epoch()).count() + k * periodNs;
        const int64_t actualNs = std::chrono::duration_cast<Ns>(d.time_since_epoch()).count();
        Check(actualNs == expectedNs, "burst after pause must pace strictly at 1 period/frame (no credit accumulation)");
    }
}

void TestDeferredCompletionFifoOrderingOnLiveDisable() {
    // Verify the ordering rule shared by NativeScreen::ScheduleExternalCompletion
    // and DisplayX::CompletionPacer::enqueueOrSend:
    // If completion #1 for token T is still deferred when completion #2 arrives
    // during a live transition to limit=0, #2 must queue behind #1 rather than overtaking it.
    struct Item { TimePoint release; uint64_t token; int serial; };
    std::vector<Item> queue;
    std::vector<int> delivered;
    int limit = 30;
    const TimePoint t0{Ns(1000000000LL)};

    auto enqueueOrDeliver = [&](TimePoint releaseAfter, uint64_t token, int serial, TimePoint now) {
        bool hasQueued = false;
        TimePoint lastForToken{};
        for (const auto& e : queue) {
            if (e.token == token) {
                if (!hasQueued || e.release > lastForToken) lastForToken = e.release;
                hasQueued = true;
            }
        }
        if (!hasQueued && (limit <= 0 || releaseAfter == TimePoint{} || now >= releaseAfter)) {
            delivered.push_back(serial);
        } else {
            const TimePoint eff = limit <= 0
                ? TimePoint::min()
                : (hasQueued ? std::max(releaseAfter, lastForToken) : releaseAfter);
            queue.push_back({eff, token, serial});
        }
    };
    auto flush = [&](uint64_t flushToken, TimePoint now) {
        const bool drainAll = limit <= 0;
        for (auto it = queue.begin(); it != queue.end();) {
            if (drainAll || (flushToken != 0 && it->token == flushToken) || it->release <= now) {
                delivered.push_back(it->serial);
                it = queue.erase(it);
            } else {
                ++it;
            }
        }
    };

    // Frame 1 deferred to t0+33ms.
    enqueueOrDeliver(t0 + Ns(33333333LL), 7, 1, t0 + Ns(5000000LL));
    Check(delivered.empty() && queue.size() == 1, "frame 1 should be deferred");
    // User disables FPS limit live; Frame 2 arrives BEFORE X11 loop flushes Frame 1.
    limit = 0;
    enqueueOrDeliver(t0 + Ns(66666666LL), 7, 2, t0 + Ns(6000000LL));
    Check(delivered.empty() && queue.size() == 2, "frame 2 must queue behind deferred frame 1 to preserve FIFO order");
    flush(0, t0 + Ns(6000000LL));
    Check(delivered == std::vector<int>({1, 2}), "drain must deliver completions in strict FIFO order [1, 2]");

    // Swapchain destroy token flush leaves other tokens untouched.
    limit = 30;
    delivered.clear();
    enqueueOrDeliver(t0 + Ns(33333333LL), 7, 10, t0);
    enqueueOrDeliver(t0 + Ns(33333333LL), 8, 20, t0);
    flush(7, t0);
    Check(delivered == std::vector<int>({10}), "token flush must drain only destroyed swapchain token 7");
    Check(queue.size() == 1 && queue.front().token == 8, "other swapchain token 8 must remain paced");
}

} // namespace

int main() {
    TestFirstFrameContract();
    TestN1FastRenderHitsTargetFps();
    TestN1SlowRenderNoHalving();
    TestN1SelfPacedDxvk();
    TestN2ParallelDxvkJitterNoBeatFrequency();
    TestN3Unbounded800FpsBurstCapped();
    TestPauseResumeNoBurstCreditAccumulation();
    TestDeferredCompletionFifoOrderingOnLiveDisable();
    std::cout << "PASS: All 8 FPS pacing math and deferred completion invariants verified" << std::endl;
    return 0;
}

package com.winlator.cmod.sysvshm;

/**
 * Pure Java allocation and lifetime coordinator for SysV shared memory segments.
 * Fallback order:
 *   1. /dev/ashmem (Android <= 14 kernels exposing ashmem)
 *   2. memfd_create (Android 15/16+ where /dev/ashmem is removed)
 *   3. android.os.SharedMemory (retaining the AutoCloseable handle so GC never closes an active fd)
 */
final class SysVSharedMemoryAllocator {

    static final class Allocation {
        final int fd;
        final AutoCloseable owner;

        Allocation(int fd, AutoCloseable owner) {
            this.fd = fd;
            this.owner = owner;
        }
    }

    interface Backend {
        int createAshmem(int index, long size);
        int createMemfd(String name, int size);
        Allocation createSharedMemory(String name, int size);
        void closeFd(int fd);
    }

    private SysVSharedMemoryAllocator() {}

    static Allocation allocate(Backend backend, int index, long size) {
        if (backend == null || size <= 0) return null;

        int fd = backend.createAshmem(index, size);
        if (fd >= 0) {
            return new Allocation(fd, null);
        }

        if (size > Integer.MAX_VALUE) {
            return null;
        }

        String name = "sysvshm-" + index;
        int intSize = (int) size;

        fd = backend.createMemfd(name, intSize);
        if (fd >= 0) {
            return new Allocation(fd, null);
        }

        Allocation shared = backend.createSharedMemory(name, intSize);
        if (shared != null && shared.fd >= 0) {
            return shared;
        }
        if (shared != null && shared.owner != null) {
            closeQuietly(shared.owner);
        }
        return null;
    }

    static void release(Backend backend, int fd, AutoCloseable owner) {
        if (owner != null) {
            // Closing SharedMemory closes its underlying fd; do not also close(fd) to avoid double-close.
            closeQuietly(owner);
        } else if (fd >= 0 && backend != null) {
            backend.closeFd(fd);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception ignored) {
        }
    }
}

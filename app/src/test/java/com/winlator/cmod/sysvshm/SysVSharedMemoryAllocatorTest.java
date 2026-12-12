package com.winlator.cmod.sysvshm;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class SysVSharedMemoryAllocatorTest {

    @Test
    public void usesAshmemFirstWhenAvailable() {
        List<String> calls = new ArrayList<>();
        SysVSharedMemoryAllocator.Backend backend = new SysVSharedMemoryAllocator.Backend() {
            @Override public int createAshmem(int index, long size) { calls.add("ashmem:" + index + ":" + size); return 17; }
            @Override public int createMemfd(String name, int size) { calls.add("memfd"); return 29; }
            @Override public SysVSharedMemoryAllocator.Allocation createSharedMemory(String name, int size) { calls.add("shared"); return null; }
            @Override public void closeFd(int fd) { calls.add("closeFd:" + fd); }
        };

        SysVSharedMemoryAllocator.Allocation alloc = SysVSharedMemoryAllocator.allocate(backend, 0, 4096L);
        assertNotNull(alloc);
        assertEquals(17, alloc.fd);
        assertNull(alloc.owner);
        assertEquals(java.util.Collections.singletonList("ashmem:0:4096"), calls);

        SysVSharedMemoryAllocator.release(backend, alloc.fd, alloc.owner);
        assertEquals(java.util.Arrays.asList("ashmem:0:4096", "closeFd:17"), calls);
    }

    @Test
    public void fallsBackToMemfdWhenAshmemIsUnavailableOnAndroid15Plus() {
        List<String> calls = new ArrayList<>();
        SysVSharedMemoryAllocator.Backend backend = new SysVSharedMemoryAllocator.Backend() {
            @Override public int createAshmem(int index, long size) { calls.add("ashmem"); return -1; }
            @Override public int createMemfd(String name, int size) { calls.add("memfd:" + name + ":" + size); return 42; }
            @Override public SysVSharedMemoryAllocator.Allocation createSharedMemory(String name, int size) { calls.add("shared"); return null; }
            @Override public void closeFd(int fd) { calls.add("closeFd:" + fd); }
        };

        SysVSharedMemoryAllocator.Allocation alloc = SysVSharedMemoryAllocator.allocate(backend, 3, 8192L);
        assertNotNull(alloc);
        assertEquals(42, alloc.fd);
        assertNull(alloc.owner);
        assertEquals(java.util.Arrays.asList("ashmem", "memfd:sysvshm-3:8192"), calls);

        SysVSharedMemoryAllocator.release(backend, alloc.fd, alloc.owner);
        assertEquals(java.util.Arrays.asList("ashmem", "memfd:sysvshm-3:8192", "closeFd:42"), calls);
    }

    @Test
    public void retainsSharedMemoryOwnerAndAvoidsDoubleCloseOnRelease() {
        List<String> calls = new ArrayList<>();
        AtomicInteger ownerCloses = new AtomicInteger(0);
        AutoCloseable fakeSharedMemory = ownerCloses::incrementAndGet;

        SysVSharedMemoryAllocator.Backend backend = new SysVSharedMemoryAllocator.Backend() {
            @Override public int createAshmem(int index, long size) { calls.add("ashmem"); return -1; }
            @Override public int createMemfd(String name, int size) { calls.add("memfd"); return -1; }
            @Override public SysVSharedMemoryAllocator.Allocation createSharedMemory(String name, int size) {
                calls.add("shared:" + name + ":" + size);
                return new SysVSharedMemoryAllocator.Allocation(88, fakeSharedMemory);
            }
            @Override public void closeFd(int fd) { calls.add("closeFd:" + fd); }
        };

        SysVSharedMemoryAllocator.Allocation alloc = SysVSharedMemoryAllocator.allocate(backend, 1, 16384L);
        assertNotNull(alloc);
        assertEquals(88, alloc.fd);
        assertSame("SharedMemory handle must be retained until segment deletion", fakeSharedMemory, alloc.owner);
        assertEquals(0, ownerCloses.get());

        SysVSharedMemoryAllocator.release(backend, alloc.fd, alloc.owner);
        assertEquals("Owner must be closed exactly once", 1, ownerCloses.get());
        assertFalse("Must not double-close fd directly when owner owns the fd", calls.contains("closeFd:88"));
    }

    @Test
    public void rejectsNonPositiveOrOverflowingFallbackSizes() {
        SysVSharedMemoryAllocator.Backend failAshmem = new SysVSharedMemoryAllocator.Backend() {
            @Override public int createAshmem(int index, long size) { return -1; }
            @Override public int createMemfd(String name, int size) { fail("Must not call memfd for invalid size"); return -1; }
            @Override public SysVSharedMemoryAllocator.Allocation createSharedMemory(String name, int size) { fail("Must not call SharedMemory for invalid size"); return null; }
            @Override public void closeFd(int fd) {}
        };

        assertNull(SysVSharedMemoryAllocator.allocate(failAshmem, 0, 0L));
        assertNull(SysVSharedMemoryAllocator.allocate(failAshmem, 0, -100L));
        assertNull(SysVSharedMemoryAllocator.allocate(failAshmem, 0, ((long) Integer.MAX_VALUE) + 1L));
    }
}

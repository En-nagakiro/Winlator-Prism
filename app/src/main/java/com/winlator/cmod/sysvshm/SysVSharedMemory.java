package com.winlator.cmod.sysvshm;

import android.os.SharedMemory;
import android.system.ErrnoException;
import android.util.SparseArray;

import com.winlator.cmod.xconnector.XConnectorEpoll;

import dalvik.annotation.optimization.FastNative;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

public class SysVSharedMemory {
    private final SparseArray<SHMemory> shmemories = new SparseArray<>();
    private int maxSHMemoryId = 0;

    static {
        System.loadLibrary("winlator");
    }

    private static final SysVSharedMemoryAllocator.Backend NATIVE_BACKEND = new SysVSharedMemoryAllocator.Backend() {
        @Override
        public int createAshmem(int index, long size) {
            return ashmemCreateRegion(index, size);
        }

        @Override
        public int createMemfd(String name, int size) {
            return createMemoryFd(name, size);
        }

        @Override
        public SysVSharedMemoryAllocator.Allocation createSharedMemory(String name, int size) {
            return createSharedMemoryAllocation(name, size);
        }

        @Override
        public void closeFd(int fd) {
            XConnectorEpoll.closeFd(fd);
        }
    };

    private static class SHMemory {
        private int fd;
        private long size;
        private ByteBuffer data;
        private AutoCloseable owner;
    }

    public int getFd(int shmid) {
        synchronized (shmemories) {
            SHMemory shmemory = shmemories.get(shmid);
            return shmemory != null ? shmemory.fd : -1;
        }
    }

    public int get(long size) {
        synchronized (shmemories) {
            int index = shmemories.size();
            SysVSharedMemoryAllocator.Allocation allocation =
                    SysVSharedMemoryAllocator.allocate(NATIVE_BACKEND, index, size);
            if (allocation == null || allocation.fd < 0) return -1;

            SHMemory shmemory = new SHMemory();
            int id = ++maxSHMemoryId;
            shmemory.fd = allocation.fd;
            shmemory.size = size;
            shmemory.owner = allocation.owner;
            shmemories.put(id, shmemory);
            return id;
        }
    }

    public void delete(int shmid) {
        synchronized (shmemories) {
            SHMemory shmemory = shmemories.get(shmid);
            if (shmemory != null) {
                int fd = shmemory.fd;
                AutoCloseable owner = shmemory.owner;
                shmemory.fd = -1;
                shmemory.owner = null;
                SysVSharedMemoryAllocator.release(NATIVE_BACKEND, fd, owner);
                shmemories.remove(shmid);
            }
        }
    }

    public void deleteAll() {
        synchronized (shmemories) {
            for (int i = shmemories.size() - 1; i >= 0; i--) delete(shmemories.keyAt(i));
        }
    }

    public ByteBuffer attach(int shmid) {
        synchronized (shmemories) {
            SHMemory shmemory = shmemories.get(shmid);
            if (shmemory != null) {
                if (shmemory.data == null) shmemory.data = mapSHMSegment(shmemory.fd, shmemory.size, 0, false);

                return shmemory.data;
            }
            else return null;
        }
    }

    public void detach(ByteBuffer data) {
        synchronized (shmemories) {
            for (int i = 0; i < shmemories.size(); i++) {
                SHMemory shmemory = shmemories.valueAt(i);
                if (shmemory.data == data) {
                    if (shmemory.data != null) {
                        unmapSHMSegment(shmemory.data, shmemory.size);
                        shmemory.data = null;
                    }
                    break;
                }
            }
        }
    }

    private static SysVSharedMemoryAllocator.Allocation createSharedMemoryAllocation(String name, int size) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                SharedMemory sharedMemory = SharedMemory.create(name, size);
                try {
                    Method method = sharedMemory.getClass().getMethod("getFd");
                    Object ret = method.invoke(sharedMemory);
                    if (ret instanceof Integer) {
                        int fd = (Integer) ret;
                        if (fd >= 0) {
                            return new SysVSharedMemoryAllocator.Allocation(fd, sharedMemory);
                        }
                    }
                }
                catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {}
                sharedMemory.close();
            }
        }
        catch (ErrnoException | RuntimeException e) {}
        return null;
    }

    @FastNative
    public static native int createMemoryFd(String name, int size);
    @FastNative
    private static native int ashmemCreateRegion(int index, long size);
    @FastNative
    public static native ByteBuffer mapSHMSegment(int fd, long size, int offset, boolean readonly);
    @FastNative
    public static native void unmapSHMSegment(ByteBuffer data, long size);
}

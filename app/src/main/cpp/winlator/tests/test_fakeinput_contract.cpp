#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <fcntl.h>
#include <linux/input.h>
#include <string>
#include <unistd.h>

static bool testBit(const unsigned long* bits, int bit) {
    const size_t wordBits = sizeof(unsigned long) * 8;
    return ((bits[bit / wordBits] >> (bit % wordBits)) & 1UL) != 0;
}

int main(int argc, char** argv) {
    assert(argc == 2);
    void* lib = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    if (!lib) {
        puts(dlerror());
        return 1;
    }
    auto opened = reinterpret_cast<int(*)(const char*, int, ...)>(dlsym(lib, "open"));
    auto callIoctl = reinterpret_cast<int(*)(int, unsigned long, ...)>(dlsym(lib, "ioctl"));
    auto closed = reinterpret_cast<int(*)(int)>(dlsym(lib, "close"));
    assert(opened && callIoctl && closed);

    std::string path = std::string(getenv("FAKE_EVDEV_DIR")) + "/event0";
    int writer = open(path.c_str(), O_RDWR | O_CREAT | O_TRUNC, 0600);
    assert(writer >= 0);
    ::close(writer);

    int fd = opened("/dev/input/event0", O_RDONLY | O_NONBLOCK);
    assert(fd >= 0);

    unsigned long keyBits[(KEY_MAX + 8 * sizeof(unsigned long)) / (8 * sizeof(unsigned long))] = {};
    assert(callIoctl(fd, EVIOCGBIT(EV_KEY, sizeof(keyBits)), keyBits) >= 0);
    assert(!testBit(keyBits, 0x138));
    assert(!testBit(keyBits, 0x139));
    for (int code = 0x13A; code <= 0x13E; code++) {
        assert(testBit(keyBits, code));
    }
    assert(testBit(keyBits, BTN_A));
    assert(testBit(keyBits, BTN_B));
    assert(testBit(keyBits, BTN_X));
    assert(testBit(keyBits, BTN_Y));
    assert(testBit(keyBits, BTN_TL));
    assert(testBit(keyBits, BTN_TR));
    assert(!testBit(keyBits, 0x132));
    assert(!testBit(keyBits, 0x135));

    unsigned long absBits[(ABS_MAX + 8 * sizeof(unsigned long)) / (8 * sizeof(unsigned long))] = {};
    assert(callIoctl(fd, EVIOCGBIT(EV_ABS, sizeof(absBits)), absBits) >= 0);
    assert(testBit(absBits, ABS_Z));
    assert(testBit(absBits, ABS_RZ));

    struct input_absinfo z{};
    assert(callIoctl(fd, EVIOCGABS(ABS_Z), &z) >= 0);
    assert(z.minimum == 0 && z.maximum == 255);
    struct input_absinfo rz{};
    assert(callIoctl(fd, EVIOCGABS(ABS_RZ), &rz) >= 0);
    assert(rz.minimum == 0 && rz.maximum == 255);

    closed(fd);
    puts("PASS: fakeinput EV_KEY bitmap matches FakeInputWriter/SDL X360 and ABS_Z/ABS_RZ stay 0..255");
    return 0;
}

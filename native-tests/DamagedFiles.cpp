// Opens many damaged copies of every test file and reads all they give: the
// index, every slide, the details and every picture a slide names. A crash,
// a sanitizer report or an answer that is not a JSON object fails. CI builds
// it with AddressSanitizer and UndefinedBehaviorSanitizer.
//
//   damaged-files FIXTURE_ROOT RELATIVE_PATH...
//
// The damage is deterministic (a fixed pseudo-random sequence), so a failure
// can be run again. Two kinds:
//  - the file's bytes: cut short at many lengths, single bytes changed at
//    many places, a run of bytes zeroed;
//  - for a ZIP package, one part at a time rewritten (stored, with a correct
//    CRC, so the damage reaches the XML reader and the slide builder): cut
//    short, bytes changed, a range removed, a range repeated, tags swapped.

#include "core/SlideCore.h"

#include <cstdint>
#include <cstring>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#include "TestZip.h"
#include "miniz.h"

namespace {

namespace core = leanslides::core;
using leanslides::tests::BuildZip;
using leanslides::tests::TestEntry;

struct Random {
    std::uint64_t state;
    std::uint32_t Next() {
        state ^= state << 13;
        state ^= state >> 7;
        state ^= state << 17;
        return static_cast<std::uint32_t>(state >> 11);
    }
    std::size_t Below(std::size_t limit) { return limit == 0 ? 0 : Next() % limit; }
};

long cases = 0;
long opened = 0;
long slidesBuilt = 0;
long failures = 0;

bool IsObject(const std::string& json) {
    return json.size() >= 2 && json.front() == '{' && json.back() == '}';
}

void Fail(const std::string& name, const std::string& what) {
    ++failures;
    std::cerr << "FAIL " << name << ": " << what << '\n';
}

void Exercise(const std::string& name, const std::string& bytes) {
    ++cases;
    const core::OpenResult result = core::OpenPresentationBytes(bytes);
    if (!result.ok || !result.presentation) {
        if (!IsObject(core::FailureJson(result))) Fail(name, "failure report");
        return;
    }
    ++opened;
    core::Presentation& deck = *result.presentation;
    if (!IsObject(deck.IndexJson())) Fail(name, "index");
    std::vector<std::string> media;
    const std::size_t count = deck.SlideCount();
    for (std::size_t index = 0; index < count && index < 40; ++index) {
        std::string json;
        std::string code;
        if (deck.SlideJson(index, json, code)) {
            ++slidesBuilt;
            if (!IsObject(json)) Fail(name, "slide " + std::to_string(index));
            const std::string key = "\"media\":\"";
            for (std::size_t at = json.find(key); at != std::string::npos; at = json.find(key, at + 1)) {
                const std::size_t end = json.find('"', at + key.size());
                if (end != std::string::npos) media.push_back(json.substr(at + key.size(), end - at - key.size()));
            }
        } else if (code.empty()) {
            Fail(name, "slide " + std::to_string(index) + " failed without a code");
        }
    }
    if (!IsObject(deck.DetailsJson())) Fail(name, "details");
    for (const std::string& id : media) {
        std::string body;
        std::string type;
        deck.Media(id, body, type);
    }
    // A slide past the end is refused, not read.
    std::string json;
    std::string code;
    if (deck.SlideJson(count, json, code)) Fail(name, "slide past the end");
}

std::vector<TestEntry> ReadEntries(const std::string& bytes) {
    std::vector<TestEntry> entries;
    mz_zip_archive zip;
    std::memset(&zip, 0, sizeof(zip));
    if (!mz_zip_reader_init_mem(&zip, bytes.data(), bytes.size(), 0)) return entries;
    const mz_uint count = mz_zip_reader_get_num_files(&zip);
    for (mz_uint index = 0; index < count; ++index) {
        mz_zip_archive_file_stat stat;
        if (!mz_zip_reader_file_stat(&zip, index, &stat) || stat.m_uncomp_size > 16u * 1024u * 1024u) continue;
        std::size_t size = 0;
        void* data = mz_zip_reader_extract_to_heap(&zip, index, &size, 0);
        if (data == nullptr) continue;
        TestEntry entry;
        entry.name = stat.m_filename;
        entry.data.assign(static_cast<const char*>(data), size);
        mz_free(data);
        entries.push_back(std::move(entry));
    }
    mz_zip_reader_end(&zip);
    return entries;
}

void DamageBytes(const std::string& name, const std::string& bytes, Random& random) {
    const std::size_t size = bytes.size();
    for (int step = 1; step < 48 && size > 0; ++step) {
        Exercise(name + " cut", bytes.substr(0, size * step / 48));
    }
    for (int step = 0; step < 160 && size > 0; ++step) {
        std::string copy = bytes;
        const std::size_t at = step < 64 ? size - 1 - std::min<std::size_t>(size - 1, step) : random.Below(size);
        copy[at] = static_cast<char>(copy[at] ^ static_cast<char>(1 + random.Below(255)));
        Exercise(name + " byte " + std::to_string(at), copy);
    }
    for (int step = 0; step < 24 && size > 0; ++step) {
        std::string copy = bytes;
        const std::size_t at = random.Below(size);
        const std::size_t length = std::min(size - at, 1 + random.Below(64));
        std::memset(&copy[at], 0, length);
        Exercise(name + " zeroed", copy);
    }
}

std::string Mutate(const std::string& data, Random& random, int kind) {
    std::string copy = data;
    const std::size_t size = copy.size();
    if (size == 0) return copy;
    switch (kind % 6) {
        case 0:
            copy.resize(random.Below(size));
            break;
        case 1:
            for (int count = 0; count < 4; ++count) {
                copy[random.Below(size)] = "<>/\"'=&;:x0 \x01\xff"[random.Below(15)];
            }
            break;
        case 2: {
            const std::size_t at = random.Below(size);
            copy.erase(at, 1 + random.Below(size - at));
            break;
        }
        case 3: {
            const std::size_t at = random.Below(size);
            const std::size_t length = 1 + random.Below(std::min<std::size_t>(size - at, 400));
            copy.insert(random.Below(size), copy.substr(at, length));
            break;
        }
        case 4: {
            // A number made huge, negative or not a number.
            static const char* values[] = {"99999999999999999999", "-2147483649", "NaN", "1e308", "-0", ""};
            std::size_t quote = copy.find("=\"", random.Below(size));
            if (quote != std::string::npos) {
                const std::size_t end = copy.find('"', quote + 2);
                if (end != std::string::npos) copy.replace(quote + 2, end - quote - 2, values[random.Below(6)]);
            }
            break;
        }
        default: {
            // Two tags swapped.
            const std::size_t first = copy.find('<', random.Below(size));
            const std::size_t second = first == std::string::npos ? first : copy.find('<', first + 1 + random.Below(200));
            if (second != std::string::npos) {
                const std::size_t firstEnd = copy.find('>', first);
                const std::size_t secondEnd = copy.find('>', second);
                if (firstEnd != std::string::npos && secondEnd != std::string::npos && firstEnd < second) {
                    const std::string a = copy.substr(first, firstEnd - first + 1);
                    const std::string b = copy.substr(second, secondEnd - second + 1);
                    copy.replace(second, b.size(), a);
                    copy.replace(first, a.size(), b);
                }
            }
            break;
        }
    }
    return copy;
}

void DamageParts(const std::string& name, const std::string& bytes, Random& random) {
    const std::vector<TestEntry> entries = ReadEntries(bytes);
    for (std::size_t part = 0; part < entries.size() && part < 400; ++part) {
        const std::string& entryName = entries[part].name;
        const bool xml = entryName.size() > 4 &&
            (entryName.compare(entryName.size() - 4, 4, ".xml") == 0 ||
             entryName.compare(entryName.size() - 5, 5, ".rels") == 0);
        const int rounds = xml ? 18 : 3;
        for (int round = 0; round < rounds; ++round) {
            std::vector<TestEntry> copy = entries;
            copy[part].data = Mutate(copy[part].data, random, round);
            Exercise(name + " part " + entryName, BuildZip(copy));
        }
    }
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 3) {
        std::cerr << "usage: damaged-files FIXTURE_ROOT RELATIVE_PATH...\n";
        return 2;
    }
    Random random{0x9E3779B97F4A7C15ull};
    for (int index = 2; index < argc; ++index) {
        std::ifstream input(std::string(argv[1]) + "/" + argv[index], std::ios::binary);
        std::ostringstream bytes;
        bytes << input.rdbuf();
        const std::string name = argv[index];
        const long before = cases;
        DamageBytes(name, bytes.str(), random);
        // Each part of a big deck would rebuild the whole archive many
        // times; its parts are the same kind as the small decks' parts.
        if (bytes.str().size() <= 100 * 1024) DamageParts(name, bytes.str(), random);
        std::cerr << name << ": " << (cases - before) << " damaged copies\n";
    }
    std::cout << cases << " damaged files, " << opened << " opened, " << slidesBuilt
              << " slides built, " << failures << " failures\n";
    return failures == 0 && cases > 0 ? 0 : 1;
}

// Writes what a core gives for each file: the index (or the failure report),
// the details, every slide model or its error code, and every picture the
// slides name, as size and CRC-32. scripts/make-goldens.sh runs it on the
// desktop's own core at the tag in third_party/desktop-files.sha256; CI runs
// it on the copy in app/src/main/cpp and compares; CoreOutputTest (on the
// emulator) writes the same text through the Android build and compares.
//
//   golden-writer FIXTURE_ROOT OUTPUT_ROOT RELATIVE_PATH...
//
// The output for RELATIVE_PATH goes to OUTPUT_ROOT/RELATIVE_PATH.txt.

#include "core/SlideCore.h"

#include <cstdint>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

namespace {

namespace core = leanslides::core;
namespace fs = std::filesystem;

std::uint32_t Crc32(const std::string& bytes) {
    std::uint32_t crc = 0xFFFFFFFFu;
    for (const unsigned char byte : bytes) {
        crc ^= byte;
        for (int bit = 0; bit < 8; ++bit) {
            crc = (crc >> 1) ^ (0xEDB88320u & (0u - (crc & 1u)));
        }
    }
    return crc ^ 0xFFFFFFFFu;
}

// The media ids a slide model names, in order: every "media":"..." string,
// with the JSON escapes the core writes (\" \\ \/ and \u00XX) decoded.
void CollectMedia(const std::string& json, std::vector<std::string>& ids) {
    const std::string key = "\"media\":\"";
    for (std::size_t at = json.find(key); at != std::string::npos; at = json.find(key, at + 1)) {
        std::string id;
        std::size_t index = at + key.size();
        while (index < json.size() && json[index] != '"') {
            char character = json[index];
            if (character == '\\' && index + 1 < json.size()) {
                const char escape = json[++index];
                if (escape == 'u' && index + 4 < json.size()) {
                    character = static_cast<char>(std::stoi(json.substr(index + 1, 4), nullptr, 16));
                    index += 4;
                } else {
                    character = escape;
                }
            }
            id.push_back(character);
            ++index;
        }
        bool seen = false;
        for (const std::string& known : ids) seen = seen || known == id;
        if (!seen) ids.push_back(id);
    }
}

std::string Describe(const std::string& bytes) {
    std::ostringstream out;
    const core::OpenResult result = core::OpenPresentationBytes(bytes);
    if (!result.ok || !result.presentation) {
        out << "index " << core::FailureJson(result) << '\n';
        return out.str();
    }
    core::Presentation& deck = *result.presentation;
    out << "index " << deck.IndexJson() << '\n';
    std::vector<std::string> media;
    for (std::size_t index = 0; index < deck.SlideCount(); ++index) {
        std::string json;
        std::string code;
        if (deck.SlideJson(index, json, code)) {
            out << "slide " << index << ' ' << json << '\n';
            CollectMedia(json, media);
        } else {
            out << "slide " << index << " error " << code << '\n';
        }
    }
    out << "details " << deck.DetailsJson() << '\n';
    for (const std::string& id : media) {
        std::string body;
        std::string type;
        if (deck.Media(id, body, type)) {
            char crc[9];
            std::snprintf(crc, sizeof(crc), "%08x", Crc32(body));
            out << "media " << id << ' ' << type << ' ' << body.size() << ' ' << crc << '\n';
        } else {
            out << "media " << id << " refused\n";
        }
    }
    return out.str();
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 4) {
        std::cerr << "usage: golden-writer FIXTURE_ROOT OUTPUT_ROOT RELATIVE_PATH...\n";
        return 2;
    }
    const fs::path fixtures = argv[1];
    const fs::path output = argv[2];
    for (int index = 3; index < argc; ++index) {
        std::ifstream input(fixtures / argv[index], std::ios::binary);
        if (!input) {
            std::cerr << "cannot read " << argv[index] << '\n';
            return 1;
        }
        std::ostringstream bytes;
        bytes << input.rdbuf();
        const fs::path target = output / (std::string(argv[index]) + ".txt");
        fs::create_directories(target.parent_path());
        std::ofstream(target, std::ios::binary) << Describe(bytes.str());
    }
    return 0;
}

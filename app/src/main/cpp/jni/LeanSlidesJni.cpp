// The JNI layer between io.github.abooodbah.leanslides.NativeCore and the
// desktop core. Every JSON answer and every string crosses as UTF-8 bytes
// (Java's "modified UTF-8" would change characters outside the BMP), so the
// Kotlin side gets exactly the bytes the desktop core writes.
//
// A deck handle is a heap-allocated shared_ptr<Presentation>. The Kotlin side
// never calls into a handle after closing it (Deck.kt holds a lock for that);
// the core's own mutex makes concurrent calls on one open deck safe.
//
// No C++ exception crosses into Java: each entry point catches everything
// and answers as the core does for a file it cannot read.

#include <jni.h>

#include <memory>
#include <new>
#include <string>

#include "core/Links.h"
#include "core/Places.h"
#include "core/SlideCore.h"
#include "windows/DeckUrl.h"

namespace {

namespace core = leanslides::core;
namespace host = leanslides::windows_host;
using Handle = std::shared_ptr<core::Presentation>;

constexpr const char* kClass = "io/github/abooodbah/leanslides/NativeCore";

Handle* FromLong(jlong handle) {
    return reinterpret_cast<Handle*>(static_cast<intptr_t>(handle));
}

std::string FromBytes(JNIEnv* env, jbyteArray array) {
    if (array == nullptr) return {};
    const jsize length = env->GetArrayLength(array);
    std::string bytes(static_cast<std::size_t>(length), '\0');
    if (length > 0) env->GetByteArrayRegion(array, 0, length, reinterpret_cast<jbyte*>(&bytes[0]));
    return bytes;
}

// Returns null when Java cannot allocate the array; the pending
// OutOfMemoryError then reaches the caller.
jbyteArray ToBytes(JNIEnv* env, const std::string& bytes) {
    if (bytes.size() > static_cast<std::size_t>(INT32_MAX)) return nullptr;
    const jsize length = static_cast<jsize>(bytes.size());
    jbyteArray array = env->NewByteArray(length);
    if (array != nullptr && length > 0) {
        env->SetByteArrayRegion(array, 0, length, reinterpret_cast<const jbyte*>(bytes.data()));
    }
    return array;
}

void SetSlot(JNIEnv* env, jobjectArray slots, jsize index, const std::string& bytes) {
    if (slots == nullptr || env->GetArrayLength(slots) <= index) return;
    jbyteArray value = ToBytes(env, bytes);
    if (value == nullptr) return;
    env->SetObjectArrayElement(slots, index, value);
    env->DeleteLocalRef(value);
}

// open(bytes, report[1]) -> handle or 0. report[0] gets the index JSON when
// there is a deck to show, otherwise the core's failure report.
jlong Open(JNIEnv* env, jclass, jbyteArray input, jobjectArray report) {
    try {
        std::string bytes = FromBytes(env, input);
        core::OpenResult result = core::OpenPresentationBytes(std::move(bytes));
        if (!result.ok || !result.presentation) {
            SetSlot(env, report, 0, core::FailureJson(result));
            return 0;
        }
        SetSlot(env, report, 0, result.presentation->IndexJson());
        return static_cast<jlong>(reinterpret_cast<intptr_t>(new Handle(std::move(result.presentation))));
    } catch (...) {
        core::OpenResult failed;
        failed.errorCode = "read-failed";
        failed.errorMessage = "LeanSlides could not read this presentation.";
        try {
            SetSlot(env, report, 0, core::FailureJson(failed));
        } catch (...) {
        }
        return 0;
    }
}

jint SlideCount(JNIEnv*, jclass, jlong handle) {
    if (handle == 0) return 0;
    const std::size_t count = (*FromLong(handle))->SlideCount();
    return count > static_cast<std::size_t>(INT32_MAX) ? INT32_MAX : static_cast<jint>(count);
}

// slide(handle, index, error[1]) -> JSON, or null with error[0] = the code.
jbyteArray Slide(JNIEnv* env, jclass, jlong handle, jint index, jobjectArray error) {
    std::string code = "read-failed";
    try {
        std::string json;
        if (handle != 0 && index >= 0 &&
            (*FromLong(handle))->SlideJson(static_cast<std::size_t>(index), json, code)) {
            return ToBytes(env, json);
        }
    } catch (...) {
        code = "read-failed";
    }
    SetSlot(env, error, 0, code);
    return nullptr;
}

jbyteArray Details(JNIEnv* env, jclass, jlong handle) {
    try {
        if (handle != 0) return ToBytes(env, (*FromLong(handle))->DetailsJson());
    } catch (...) {
    }
    return nullptr;
}

// media(handle, id, type[1]) -> bytes, or null when the core refuses.
jbyteArray Media(JNIEnv* env, jclass, jlong handle, jbyteArray id, jobjectArray type) {
    try {
        std::string body;
        std::string contentType;
        if (handle != 0 && (*FromLong(handle))->Media(FromBytes(env, id), body, contentType)) {
            SetSlot(env, type, 0, contentType);
            return ToBytes(env, body);
        }
    } catch (...) {
    }
    return nullptr;
}

// The keys cross as "<content key>\t<name key>"; the name key can be empty.
core::PlaceKeys KeysFrom(const std::string& text) {
    const std::size_t tab = text.find('\t');
    if (tab == std::string::npos) return {};
    return {text.substr(0, tab), text.substr(tab + 1)};
}

jbyteArray PlaceKeys(JNIEnv* env, jclass, jlong handle, jbyteArray name) {
    try {
        if (handle == 0) return nullptr;
        const core::PlaceKeys keys = (*FromLong(handle))->PlaceKeysFor(FromBytes(env, name));
        return ToBytes(env, keys.content + '\t' + keys.name);
    } catch (...) {
        return nullptr;
    }
}

jint PlaceGet(JNIEnv* env, jclass, jbyteArray text, jbyteArray keys) {
    try {
        core::PlaceStore places;
        places.Load(FromBytes(env, text));
        const auto slide = places.Get(KeysFrom(FromBytes(env, keys)));
        return slide ? static_cast<jint>(*slide) : -1;
    } catch (...) {
        return -1;
    }
}

jbyteArray PlaceSet(JNIEnv* env, jclass, jbyteArray text, jbyteArray keys, jint slide, jlong seconds) {
    try {
        if (slide < 0 || seconds < 0) return nullptr;
        core::PlaceStore places;
        places.Load(FromBytes(env, text));
        if (!places.Set(KeysFrom(FromBytes(env, keys)), static_cast<std::uint32_t>(slide),
                        static_cast<std::uint64_t>(seconds))) {
            return nullptr;
        }
        return ToBytes(env, places.Serialize());
    } catch (...) {
        return nullptr;
    }
}

jbyteArray FirstSlide(JNIEnv* env, jclass, jlong handle, jint place) {
    try {
        if (handle == 0 || place < 0) return nullptr;
        const std::string first = (*FromLong(handle))->FirstSlideJson(static_cast<std::size_t>(place));
        return first.empty() ? nullptr : ToBytes(env, first);
    } catch (...) {
        return nullptr;
    }
}

void Close(JNIEnv*, jclass, jlong handle) {
    delete FromLong(handle);
}

jbyteArray NormalizeLink(JNIEnv* env, jclass, jbyteArray href) {
    try {
        const auto link = core::NormalizeExternalLink(FromBytes(env, href));
        if (link) return ToBytes(env, *link);
    } catch (...) {
    }
    return nullptr;
}

// serve(handle, url, tab, generation, type[1]) -> body, or null for 404.
// The desktop host's ServeDeck (src/windows/App.cpp) for one deck: the
// address is parsed by the desktop's DeckUrl.h, only the deck on screen is
// answered, a slide the core cannot build answers {"error":"<code>"}, a slide
// past the end and any picture type but PNG, JPEG, GIF and BMP get 404.
jbyteArray Serve(JNIEnv* env, jclass, jlong handle, jbyteArray url, jint tab, jint generation,
                 jobjectArray type) {
    try {
        const auto request = host::ParseDeckUrl(FromBytes(env, url));
        if (!request || tab <= 0 || generation <= 0 ||
            !host::IsCurrentDeckRequest(*request, handle != 0, static_cast<unsigned>(tab),
                                        static_cast<unsigned>(generation), static_cast<unsigned>(tab))) {
            return nullptr;
        }
        core::Presentation& deck = **FromLong(handle);
        std::string body;
        std::string contentType = "application/json; charset=utf-8";
        switch (request->resource) {
            case host::DeckResource::Index:
                body = deck.IndexJson();
                break;
            case host::DeckResource::Details:
                body = deck.DetailsJson();
                break;
            case host::DeckResource::Slide: {
                if (request->slide >= deck.SlideCount()) return nullptr;
                std::string errorCode;
                if (!deck.SlideJson(request->slide, body, errorCode)) {
                    body = "{\"error\":\"";
                    core::AppendJsonString(body, errorCode.empty() ? "read-failed" : errorCode);
                    body += "\"}";
                }
                break;
            }
            case host::DeckResource::Media:
                if (!deck.Media(request->mediaId, body, contentType) || !host::IsServableMediaType(contentType)) {
                    return nullptr;
                }
                break;
        }
        SetSlot(env, type, 0, contentType);
        return ToBytes(env, body);
    } catch (...) {
        return nullptr;
    }
}

const JNINativeMethod kMethods[] = {
    {const_cast<char*>("serve"), const_cast<char*>("(J[BII[[B)[B"), reinterpret_cast<void*>(Serve)},
    {const_cast<char*>("open"), const_cast<char*>("([B[[B)J"), reinterpret_cast<void*>(Open)},
    {const_cast<char*>("slideCount"), const_cast<char*>("(J)I"), reinterpret_cast<void*>(SlideCount)},
    {const_cast<char*>("slide"), const_cast<char*>("(JI[[B)[B"), reinterpret_cast<void*>(Slide)},
    {const_cast<char*>("details"), const_cast<char*>("(J)[B"), reinterpret_cast<void*>(Details)},
    {const_cast<char*>("media"), const_cast<char*>("(J[B[[B)[B"), reinterpret_cast<void*>(Media)},
    {const_cast<char*>("placeKeys"), const_cast<char*>("(J[B)[B"), reinterpret_cast<void*>(PlaceKeys)},
    {const_cast<char*>("placeGet"), const_cast<char*>("([B[B)I"), reinterpret_cast<void*>(PlaceGet)},
    {const_cast<char*>("placeSet"), const_cast<char*>("([B[BIJ)[B"), reinterpret_cast<void*>(PlaceSet)},
    {const_cast<char*>("firstSlide"), const_cast<char*>("(JI)[B"), reinterpret_cast<void*>(FirstSlide)},
    {const_cast<char*>("close"), const_cast<char*>("(J)V"), reinterpret_cast<void*>(Close)},
    {const_cast<char*>("normalizeLink"), const_cast<char*>("([B)[B"), reinterpret_cast<void*>(NormalizeLink)},
};

}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass type = env->FindClass(kClass);
    if (type == nullptr) return JNI_ERR;
    if (env->RegisterNatives(type, kMethods, sizeof(kMethods) / sizeof(kMethods[0])) != JNI_OK) return JNI_ERR;
    return JNI_VERSION_1_6;
}

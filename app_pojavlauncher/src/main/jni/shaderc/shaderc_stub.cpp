#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <vector>
#include <string>
#include <android/log.h>

#define LOG_TAG "ShadercStub"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define SPV_EXPORT __attribute__((visibility("default")))

extern "C" {

// ---------------------------------------------------------------------------
// shaderc API (all 45 symbols required by org.lwjgl.util.shaderc.Shaderc)
// ---------------------------------------------------------------------------

typedef struct shaderc_compiler* shaderc_compiler_t;
typedef struct shaderc_compile_options* shaderc_compile_options_t;
typedef struct shaderc_compilation_result* shaderc_compilation_result_t;

typedef enum {
    shaderc_vertex_shader = 0,
    shaderc_fragment_shader,
    shaderc_compute_shader,
    shaderc_geometry_shader,
    shaderc_tess_control_shader,
    shaderc_tess_evaluation_shader,
    shaderc_glsl_infer_from_source,
    shaderc_glsl_standard_infer_from_source,
    shaderc_spirv_assembly
} shaderc_shader_kind;

typedef enum {
    shaderc_compilation_status_success = 0,
    shaderc_compilation_status_invalid_stage,
    shaderc_compilation_status_compilation_error,
    shaderc_compilation_status_internal_error,
    shaderc_compilation_status_null_result_object,
    shaderc_compilation_status_invalid_assembly,
    shaderc_compilation_status_validation_error,
    shaderc_compilation_status_transformation_error,
    shaderc_compilation_status_configuration_error
} shaderc_compilation_status;

typedef enum {
    shaderc_source_language_glsl = 0,
    shaderc_source_language_hlsl
} shaderc_source_language;

typedef enum {
    shaderc_optimization_level_zero = 0,
    shaderc_optimization_level_size,
    shaderc_optimization_level_performance
} shaderc_optimization_level;

struct shaderc_compiler {
    int dummy;
};

struct shaderc_compile_options {
    int dummy;
};

struct shaderc_compilation_result {
    std::vector<char> output_bytes;
    std::string error_message;
    shaderc_compilation_status status;
};

SPV_EXPORT shaderc_compiler_t shaderc_compiler_initialize(void) {
    return new shaderc_compiler{0};
}

SPV_EXPORT void shaderc_compiler_release(shaderc_compiler_t compiler) {
    delete compiler;
}

SPV_EXPORT shaderc_compile_options_t shaderc_compile_options_initialize(void) {
    return new shaderc_compile_options{0};
}

SPV_EXPORT shaderc_compile_options_t shaderc_compile_options_clone(const shaderc_compile_options_t options) {
    return new shaderc_compile_options{options ? options->dummy : 0};
}

SPV_EXPORT void shaderc_compile_options_release(shaderc_compile_options_t options) {
    delete options;
}

SPV_EXPORT void shaderc_compile_options_add_macro_definition(shaderc_compile_options_t options, const char* name, size_t name_length, const char* value, size_t value_length) {}
SPV_EXPORT void shaderc_compile_options_set_source_language(shaderc_compile_options_t options, shaderc_source_language lang) {}
SPV_EXPORT void shaderc_compile_options_set_generate_debug_info(shaderc_compile_options_t options) {}
SPV_EXPORT void shaderc_compile_options_set_optimization_level(shaderc_compile_options_t options, shaderc_optimization_level level) {}
SPV_EXPORT void shaderc_compile_options_set_forced_version_profile(shaderc_compile_options_t options, int version, int profile) {}
SPV_EXPORT void shaderc_compile_options_set_include_callbacks(shaderc_compile_options_t options, void* resolver, void* result_releaser, void* user_data) {}
SPV_EXPORT void shaderc_compile_options_set_suppress_warnings(shaderc_compile_options_t options) {}
SPV_EXPORT void shaderc_compile_options_set_target_env(shaderc_compile_options_t options, int target, uint32_t version) {}
SPV_EXPORT void shaderc_compile_options_set_target_spirv(shaderc_compile_options_t options, int version) {}
SPV_EXPORT void shaderc_compile_options_set_warnings_as_errors(shaderc_compile_options_t options) {}
SPV_EXPORT void shaderc_compile_options_set_limit(shaderc_compile_options_t options, int limit, int value) {}
SPV_EXPORT void shaderc_compile_options_set_auto_bind_uniforms(shaderc_compile_options_t options, bool auto_bind) {}
SPV_EXPORT void shaderc_compile_options_set_auto_combined_image_sampler(shaderc_compile_options_t options, bool upgrade) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_io_mapping(shaderc_compile_options_t options, bool hlsl_iomap) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_offsets(shaderc_compile_options_t options, bool hlsl_offsets) {}
SPV_EXPORT void shaderc_compile_options_set_binding_base(shaderc_compile_options_t options, int kind, uint32_t base) {}
SPV_EXPORT void shaderc_compile_options_set_binding_base_for_stage(shaderc_compile_options_t options, int shader_kind, int kind, uint32_t base) {}
SPV_EXPORT void shaderc_compile_options_set_preserve_bindings(shaderc_compile_options_t options, bool preserve_bindings) {}
SPV_EXPORT void shaderc_compile_options_set_max_id_bound(shaderc_compile_options_t options, uint32_t max_id_bound) {}
SPV_EXPORT void shaderc_compile_options_set_auto_map_locations(shaderc_compile_options_t options, bool auto_map) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_register_set_and_binding_for_stage(shaderc_compile_options_t options, int shader_kind, const char* reg, const char* set, const char* binding) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_register_set_and_binding(shaderc_compile_options_t options, const char* reg, const char* set, const char* binding) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_functionality1(shaderc_compile_options_t options, bool enable) {}
SPV_EXPORT void shaderc_compile_options_set_hlsl_16bit_types(shaderc_compile_options_t options, bool enable) {}
SPV_EXPORT void shaderc_compile_options_set_vulkan_rules_relaxed(shaderc_compile_options_t options, bool enable) {}
SPV_EXPORT void shaderc_compile_options_set_invert_y(shaderc_compile_options_t options, bool enable) {}
SPV_EXPORT void shaderc_compile_options_set_nan_clamp(shaderc_compile_options_t options, bool enable) {}

SPV_EXPORT
shaderc_compilation_result_t shaderc_compile_into_spv(
    const shaderc_compiler_t compiler,
    const char* source_text,
    size_t source_text_size,
    shaderc_shader_kind shader_kind,
    const char* input_file_name,
    const char* entry_point_name,
    const shaderc_compile_options_t additional_options) {

    auto* result = new shaderc_compilation_result();
    result->status = shaderc_compilation_status_success;

    const uint32_t dummy_spirv[] = {
        0x07230230,
        0x00010000,
        0x00080001,
        0x00000001,
        0x00000000
    };

    result->output_bytes.resize(sizeof(dummy_spirv));
    std::memcpy(result->output_bytes.data(), dummy_spirv, sizeof(dummy_spirv));
    return result;
}

SPV_EXPORT
shaderc_compilation_result_t shaderc_compile_into_spv_assembly(
    const shaderc_compiler_t compiler,
    const char* source_text,
    size_t source_text_size,
    shaderc_shader_kind shader_kind,
    const char* input_file_name,
    const char* entry_point_name,
    const shaderc_compile_options_t additional_options) {
    auto* result = new shaderc_compilation_result();
    result->status = shaderc_compilation_status_success;
    return result;
}

SPV_EXPORT
shaderc_compilation_result_t shaderc_compile_into_preprocessed_text(
    const shaderc_compiler_t compiler,
    const char* source_text,
    size_t source_text_size,
    shaderc_shader_kind shader_kind,
    const char* input_file_name,
    const char* entry_point_name,
    const shaderc_compile_options_t additional_options) {
    auto* result = new shaderc_compilation_result();
    result->status = shaderc_compilation_status_success;
    if (source_text && source_text_size > 0) {
        result->output_bytes.assign(source_text, source_text + source_text_size);
    }
    return result;
}

SPV_EXPORT
shaderc_compilation_result_t shaderc_assemble_into_spv(
    const shaderc_compiler_t compiler,
    const char* source_assembly,
    size_t source_assembly_size,
    const shaderc_compile_options_t additional_options) {
    return shaderc_compile_into_spv(compiler, source_assembly, source_assembly_size, shaderc_spirv_assembly, "asm", "main", additional_options);
}

SPV_EXPORT void shaderc_result_release(shaderc_compilation_result_t result) {
    delete result;
}

SPV_EXPORT size_t shaderc_result_get_length(const shaderc_compilation_result_t result) {
    if (!result) return 0;
    return result->output_bytes.size();
}

SPV_EXPORT size_t shaderc_result_get_num_bytes(const shaderc_compilation_result_t result) {
    if (!result) return 0;
    return result->output_bytes.size();
}

SPV_EXPORT const char* shaderc_result_get_bytes(const shaderc_compilation_result_t result) {
    if (!result || result->output_bytes.empty()) return nullptr;
    return result->output_bytes.data();
}

SPV_EXPORT shaderc_compilation_status shaderc_result_get_compilation_status(const shaderc_compilation_result_t result) {
    if (!result) return shaderc_compilation_status_null_result_object;
    return result->status;
}

SPV_EXPORT size_t shaderc_result_get_num_warnings(const shaderc_compilation_result_t result) {
    return 0;
}

SPV_EXPORT size_t shaderc_result_get_num_errors(const shaderc_compilation_result_t result) {
    return 0;
}

SPV_EXPORT const char* shaderc_result_get_error_message(const shaderc_compilation_result_t result) {
    if (!result || result->error_message.empty()) return "";
    return result->error_message.c_str();
}

SPV_EXPORT void shaderc_get_spv_version(unsigned int* version, unsigned int* revision) {
    if (version) *version = 0x00010600;
    if (revision) *revision = 1;
}

SPV_EXPORT bool shaderc_parse_version_profile(const char* str, int* version, int* profile) {
    if (version) *version = 450;
    if (profile) *profile = 0;
    return true;
}

// ---------------------------------------------------------------------------
// SPIRV-Tools (spv*) API required by LWJGL org.lwjgl.util.shaderc.SPV
// ---------------------------------------------------------------------------

typedef int spv_result_t;
typedef int spv_target_env;
typedef int spv_validator_limit;
typedef void* spv_context;
typedef const void* spv_const_context;
typedef void* spv_validator_options;
typedef const void* spv_const_validator_options;
typedef void* spv_optimizer_options;
typedef void* spv_optimizer_t;
typedef void* spv_reducer_options;
typedef void* spv_fuzzer_options;
typedef void* spv_message_consumer;
typedef void* spv_parsed_header_fn_t;
typedef void* spv_parsed_instruction_fn_t;

typedef struct spv_position_t {
    size_t line;
    size_t column;
    size_t index;
} spv_position_t;
typedef const spv_position_t* spv_position;

typedef struct spv_diagnostic_t {
    spv_position_t position;
    char* error;
    bool isTextSource;
} spv_diagnostic_t;
typedef spv_diagnostic_t* spv_diagnostic;

typedef struct spv_binary_t {
    uint32_t* code;
    size_t wordCount;
} spv_binary_t;
typedef spv_binary_t* spv_binary;
typedef const spv_binary_t* spv_const_binary;

typedef struct spv_text_t {
    char* str;
    size_t length;
} spv_text_t;
typedef spv_text_t* spv_text;

struct spv_stub_handle {
    int value;
};

static const spv_result_t SPV_SUCCESS_CODE = 0;

SPV_EXPORT const char* spvSoftwareVersionString(void) {
    return "SPIRV-Tools v2025.1";
}

SPV_EXPORT const char* spvSoftwareVersionDetailsString(void) {
    return "SPIRV-Tools v2025.1 (CrazeLauncher stub)";
}

SPV_EXPORT const char* spvTargetEnvDescription(spv_target_env env) {
    return "SPIR-V 1.6";
}

SPV_EXPORT const char* spvOpcodeString(uint32_t opcode) {
    return "Unknown";
}

SPV_EXPORT bool spvParseTargetEnv(const char* s, spv_target_env* env) {
    if (env) *env = 0;
    return true;
}

SPV_EXPORT bool spvParseVulkanEnv(uint32_t vulkan_ver, uint32_t spirv_ver, spv_target_env* env) {
    if (env) *env = 0;
    return true;
}

SPV_EXPORT spv_context spvContextCreate(spv_target_env env) {
    return new spv_stub_handle{env};
}

SPV_EXPORT void spvContextDestroy(spv_context context) {
    delete static_cast<spv_stub_handle*>(context);
}

SPV_EXPORT spv_validator_options spvValidatorOptionsCreate(void) {
    return new spv_stub_handle{0};
}

SPV_EXPORT void spvValidatorOptionsDestroy(spv_validator_options options) {
    delete static_cast<spv_stub_handle*>(options);
}

SPV_EXPORT void spvValidatorOptionsSetUniversalLimit(spv_validator_options options, spv_validator_limit limit_type, uint32_t limit) {}
SPV_EXPORT void spvValidatorOptionsSetRelaxStoreStruct(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetRelaxLogicalPointer(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetBeforeHlslLegalization(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetRelaxBlockLayout(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetUniformBufferStandardLayout(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetScalarBlockLayout(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetWorkgroupScalarBlockLayout(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetSkipBlockLayout(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetAllowLocalSizeId(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetAllowOffsetTextureOperand(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetAllowVulkan32BitBitwise(spv_validator_options options, bool val) {}
SPV_EXPORT void spvValidatorOptionsSetFriendlyNames(spv_validator_options options, bool val) {}

SPV_EXPORT spv_optimizer_options spvOptimizerOptionsCreate(void) {
    return new spv_stub_handle{0};
}

SPV_EXPORT void spvOptimizerOptionsDestroy(spv_optimizer_options options) {
    delete static_cast<spv_stub_handle*>(options);
}

SPV_EXPORT void spvOptimizerOptionsSetRunValidator(spv_optimizer_options options, bool val) {}
SPV_EXPORT void spvOptimizerOptionsSetValidatorOptions(spv_optimizer_options options, spv_validator_options val) {}
SPV_EXPORT void spvOptimizerOptionsSetMaxIdBound(spv_optimizer_options options, uint32_t val) {}
SPV_EXPORT void spvOptimizerOptionsSetPreserveBindings(spv_optimizer_options options, bool val) {}
SPV_EXPORT void spvOptimizerOptionsSetPreserveSpecConstants(spv_optimizer_options options, bool val) {}

SPV_EXPORT spv_optimizer_t* spvOptimizerCreate(spv_target_env env) {
    return reinterpret_cast<spv_optimizer_t*>(new spv_stub_handle{env});
}

SPV_EXPORT void spvOptimizerDestroy(spv_optimizer_t* optimizer) {
    delete reinterpret_cast<spv_stub_handle*>(optimizer);
}

SPV_EXPORT void spvOptimizerSetMessageConsumer(spv_optimizer_t* optimizer, spv_message_consumer consumer) {}
SPV_EXPORT void spvOptimizerRegisterLegalizationPasses(spv_optimizer_t* optimizer) {}
SPV_EXPORT void spvOptimizerRegisterPerformancePasses(spv_optimizer_t* optimizer) {}
SPV_EXPORT void spvOptimizerRegisterSizePasses(spv_optimizer_t* optimizer) {}
SPV_EXPORT bool spvOptimizerRegisterPassFromFlag(spv_optimizer_t* optimizer, const char* flag) { return true; }
SPV_EXPORT bool spvOptimizerRegisterPassesFromFlags(spv_optimizer_t* optimizer, const char** flags, size_t flag_count) { return true; }
SPV_EXPORT bool spvOptimizerRegisterPassesFromFlagsWhilePreservingTheInterface(spv_optimizer_t* optimizer, const char** flags, size_t flag_count) { return true; }

SPV_EXPORT spv_result_t spvOptimizerRun(spv_optimizer_t* optimizer, const uint32_t* binary, size_t word_count, spv_binary* optimized_binary, spv_optimizer_options options) {
    if (optimized_binary) {
        auto* out = new spv_binary_t();
        out->wordCount = word_count;
        if (binary && word_count > 0) {
            out->code = new uint32_t[word_count];
            std::memcpy(out->code, binary, word_count * sizeof(uint32_t));
        } else {
            out->code = nullptr;
        }
        *optimized_binary = out;
    }
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_reducer_options spvReducerOptionsCreate(void) {
    return new spv_stub_handle{0};
}

SPV_EXPORT void spvReducerOptionsDestroy(spv_reducer_options options) {
    delete static_cast<spv_stub_handle*>(options);
}

SPV_EXPORT void spvReducerOptionsSetStepLimit(spv_reducer_options options, uint32_t step_limit) {}
SPV_EXPORT void spvReducerOptionsSetFailOnValidationError(spv_reducer_options options, bool fail_on_validation_error) {}
SPV_EXPORT void spvReducerOptionsSetTargetFunction(spv_reducer_options options, uint32_t target_function) {}

SPV_EXPORT spv_fuzzer_options spvFuzzerOptionsCreate(void) {
    return new spv_stub_handle{0};
}

SPV_EXPORT void spvFuzzerOptionsDestroy(spv_fuzzer_options options) {
    delete static_cast<spv_stub_handle*>(options);
}

SPV_EXPORT void spvFuzzerOptionsEnableReplayValidation(spv_fuzzer_options options) {}
SPV_EXPORT void spvFuzzerOptionsSetRandomSeed(spv_fuzzer_options options, uint32_t seed) {}
SPV_EXPORT void spvFuzzerOptionsSetReplayRange(spv_fuzzer_options options, int32_t range) {}
SPV_EXPORT void spvFuzzerOptionsSetShrinkerStepLimit(spv_fuzzer_options options, uint32_t shrinker_step_limit) {}
SPV_EXPORT void spvFuzzerOptionsEnableFuzzerPassValidation(spv_fuzzer_options options) {}
SPV_EXPORT void spvFuzzerOptionsEnableAllPasses(spv_fuzzer_options options) {}

SPV_EXPORT spv_diagnostic spvDiagnosticCreate(spv_position position, const char* message) {
    auto* diag = new spv_diagnostic_t();
    if (position) {
        diag->position = *position;
    } else {
        diag->position = {0, 0, 0};
    }
    if (message) {
        size_t len = std::strlen(message) + 1;
        diag->error = new char[len];
        std::memcpy(diag->error, message, len);
    } else {
        diag->error = nullptr;
    }
    diag->isTextSource = false;
    return diag;
}

SPV_EXPORT void spvDiagnosticDestroy(spv_diagnostic diagnostic) {
    if (!diagnostic) return;
    delete[] diagnostic->error;
    delete diagnostic;
}

SPV_EXPORT spv_result_t spvDiagnosticPrint(spv_diagnostic diagnostic) {
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT void spvBinaryDestroy(spv_binary binary) {
    if (!binary) return;
    delete[] binary->code;
    delete binary;
}

SPV_EXPORT void spvTextDestroy(spv_text text) {
    if (!text) return;
    delete[] text->str;
    delete text;
}

SPV_EXPORT spv_result_t spvTextToBinary(spv_const_context context, const char* text, size_t length, spv_binary* binary, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    if (binary) {
        auto* out = new spv_binary_t();
        out->code = new uint32_t[5]{0x07230230, 0x00010000, 0x00080001, 0x00000001, 0x00000000};
        out->wordCount = 5;
        *binary = out;
    }
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_result_t spvTextToBinaryWithOptions(spv_const_context context, const char* text, size_t length, uint32_t options, spv_binary* binary, spv_diagnostic* diagnostic) {
    return spvTextToBinary(context, text, length, binary, diagnostic);
}

SPV_EXPORT spv_result_t spvBinaryToText(spv_const_context context, const uint32_t* binary, size_t word_count, uint32_t options, spv_text* text, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    if (text) {
        auto* out = new spv_text_t();
        out->str = new char[1]{'\0'};
        out->length = 0;
        *text = out;
    }
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_result_t spvBinaryParse(spv_const_context context, void* user_data, const uint32_t* words, size_t num_words, spv_parsed_header_fn_t parse_header, spv_parsed_instruction_fn_t parse_instruction, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_result_t spvValidate(spv_const_context context, spv_const_binary binary, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_result_t spvValidateWithOptions(spv_const_context context, spv_const_validator_options options, spv_const_binary binary, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    return SPV_SUCCESS_CODE;
}

SPV_EXPORT spv_result_t spvValidateBinary(spv_const_context context, const uint32_t* words, size_t num_words, spv_diagnostic* diagnostic) {
    if (diagnostic) *diagnostic = nullptr;
    return SPV_SUCCESS_CODE;
}

} // extern "C"

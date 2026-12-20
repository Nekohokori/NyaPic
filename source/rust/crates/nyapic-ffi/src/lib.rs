mod api;

use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_nyapic_core_data_NativeBridge_call(
    mut env: JNIEnv<'_>,
    _this: JObject<'_>,
    request: JString<'_>,
) -> jstring {
    let input: String = match env.get_string(&request) {
        Ok(value) => value.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let response = match std::panic::catch_unwind(|| api::handle(&input)) {
        Ok(value) => value,
        Err(_) => api::error_json("内部错误"),
    };
    match env.new_string(response) {
        Ok(value) => value.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

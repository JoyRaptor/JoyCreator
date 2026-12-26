//! The JNI functions, and the two things the engine calls back in Java: events and the vault.

use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    path::PathBuf,
    ptr,
    sync::Arc,
};

use jni::{
    JNIEnv, JavaVM,
    objects::{GlobalRef, JByteArray, JClass, JObject, JString, JValue},
    sys::jstring,
};
use joyportal_engine::{EventFn, Vault, VaultError};
use zeroize::Zeroizing;

use crate::engine::Slot;

static ENGINE: Slot = Slot::new();

/// Runs `work` in Java from any thread, with its local references thrown away after.
fn in_java<T>(
    vm: &JavaVM,
    work: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<T>,
) -> Result<T, VaultError> {
    let plain = |e: jni::errors::Error| VaultError(e.to_string());
    // Stays attached until the thread ends, when it is detached by itself.
    let mut env = vm.attach_current_thread_permanently().map_err(plain)?;
    let done = env.with_local_frame(16, work);
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    done.map_err(plain)
}

/// `PortalVault` in Java.
struct JavaVault {
    vm: JavaVM,
    vault: GlobalRef,
}

impl Vault for JavaVault {
    fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
        in_java(&self.vm, |env| {
            let name = env.new_string(name)?;
            let got = env
                .call_method(
                    &self.vault,
                    "read",
                    "(Ljava/lang/String;)[B",
                    &[JValue::Object(&name)],
                )?
                .l()?;
            if got.is_null() {
                return Ok(None);
            }
            let bytes = env.convert_byte_array(JByteArray::from(got))?;
            Ok(Some(Zeroizing::new(bytes)))
        })
    }

    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        in_java(&self.vm, |env| {
            let name = env.new_string(name)?;
            let secret = env.byte_array_from_slice(secret)?;
            env.call_method(
                &self.vault,
                "write",
                "(Ljava/lang/String;[B)V",
                &[JValue::Object(&name), JValue::Object(&secret)],
            )?;
            Ok(())
        })
    }

    fn delete(&self, name: &str) -> Result<(), VaultError> {
        in_java(&self.vm, |env| {
            let name = env.new_string(name)?;
            env.call_method(
                &self.vault,
                "delete",
                "(Ljava/lang/String;)V",
                &[JValue::Object(&name)],
            )?;
            Ok(())
        })
    }
}

/// The network parts of the engine ask Android for the DNS servers through this.
#[cfg(target_os = "android")]
fn give_context(env: &mut JNIEnv, context: &JObject) -> jni::errors::Result<()> {
    static ONCE: std::sync::Once = std::sync::Once::new();
    let vm = env.get_java_vm()?;
    let held = env.new_global_ref(context)?;
    ONCE.call_once(|| {
        // SAFETY: the pointers stay good until the process ends: the VM does, and the reference is never dropped.
        unsafe {
            ndk_context::initialize_android_context(
                vm.get_java_vm_pointer().cast(),
                held.as_obj().as_raw().cast(),
            );
        }
        std::mem::forget(held);
    });
    Ok(())
}

fn text(env: &mut JNIEnv, s: &JString) -> jni::errors::Result<String> {
    Ok(env.get_string(s)?.into())
}

fn answer(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map_or(ptr::null_mut(), jni::objects::JString::into_raw)
}

/// `String start(Context app, String dataDir, String receiveDir, String name, Object vault, Events events)`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_start<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    context: JObject<'a>,
    data_dir: JString<'a>,
    receive_dir: JString<'a>,
    name: JString<'a>,
    vault: JObject<'a>,
    events: JObject<'a>,
) -> jstring {
    let said = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<String> {
        #[cfg(target_os = "android")]
        give_context(&mut env, &context)?;
        let _ = &context;
        let data = PathBuf::from(text(&mut env, &data_dir)?);
        let receive = PathBuf::from(text(&mut env, &receive_dir)?);
        let name = text(&mut env, &name)?;
        let vault = JavaVault {
            vm: env.get_java_vm()?,
            vault: env.new_global_ref(&vault)?,
        };
        let vm = env.get_java_vm()?;
        let listener = env.new_global_ref(&events)?;
        let events: EventFn = Arc::new(move |json| {
            let _ = in_java(&vm, |env| {
                let json = env.new_string(&json)?;
                env.call_method(
                    &listener,
                    "onEvent",
                    "(Ljava/lang/String;)V",
                    &[JValue::Object(&json)],
                )?;
                Ok(())
            });
        });
        Ok(ENGINE.start(data, receive, name, Box::new(vault), events))
    }));
    let said = match said {
        Ok(Ok(s)) => s,
        _ => "Joy Portal did not start.".to_owned(),
    };
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    answer(&mut env, &said)
}

/// `String command(String json)`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_command<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    json: JString<'a>,
) -> jstring {
    let said = catch_unwind(AssertUnwindSafe(|| {
        text(&mut env, &json).map(|j| ENGINE.command(&j)).ok()
    }))
    .ok()
    .flatten()
    .unwrap_or_else(|| r#"{"ok":false,"error":"Joy Portal could not do that."}"#.to_owned());
    answer(&mut env, &said)
}

/// `void stop()`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_stop<'a>(
    _env: JNIEnv<'a>,
    _class: JClass<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| ENGINE.stop()));
}

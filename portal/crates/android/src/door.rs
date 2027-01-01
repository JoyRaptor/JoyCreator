//! The JNI functions, and the two things the engine calls back in Java: events and the vault.

use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    path::{Path, PathBuf},
    ptr,
    sync::Arc,
};

use jni::{
    JNIEnv, JavaVM,
    objects::{GlobalRef, JByteArray, JClass, JObject, JObjectArray, JString, JValue},
    sys::{jboolean, jint, jlong, jstring},
};
use joyportal_engine::{EventFn, Vault, VaultError, VideoFormat, VideoPicture, VideoSink};
use zeroize::Zeroizing;

use crate::{
    engine::{SHELF, Slot, WALL_MAX},
    files::Files,
    show::{Made, Phone},
};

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

/// `PortalVideo` in Java: the pictures of a watched screen, never as JSON.
struct JavaVideo {
    vm: JavaVM,
    video: GlobalRef,
}

impl VideoSink for JavaVideo {
    fn sound(&self, seq: u32, pcm: &[u8]) {
        let _ = in_java(&self.vm, |env| {
            let pcm = env.byte_array_from_slice(pcm)?;
            env.call_method(
                &self.video,
                "sound",
                "(I[B)V",
                &[JValue::Int(seq as i32), JValue::Object(&pcm)],
            )?;
            Ok(())
        });
    }

    fn started(&self, watch: &str, format: &VideoFormat<'_>) {
        let _ = in_java(&self.vm, |env| {
            let watch = env.new_string(watch)?;
            let config = env.byte_array_from_slice(format.config)?;
            env.call_method(
                &self.video,
                "started",
                "(Ljava/lang/String;II[B)V",
                &[
                    JValue::Object(&watch),
                    JValue::Int(format.width as i32),
                    JValue::Int(format.height as i32),
                    JValue::Object(&config),
                ],
            )?;
            Ok(())
        });
    }

    fn picture(&self, watch: &str, picture: &VideoPicture<'_>) {
        let _ = in_java(&self.vm, |env| {
            let watch = env.new_string(watch)?;
            let data = env.byte_array_from_slice(picture.data)?;
            env.call_method(
                &self.video,
                "picture",
                "(Ljava/lang/String;IJZ[B)V",
                &[
                    JValue::Object(&watch),
                    JValue::Int(picture.seq as i32),
                    JValue::Long(picture.time_us as i64),
                    JValue::Bool(u8::from(picture.key)),
                    JValue::Object(&data),
                ],
            )?;
            Ok(())
        });
    }

    fn ended(&self, watch: &str) {
        let _ = in_java(&self.vm, |env| {
            let watch = env.new_string(watch)?;
            env.call_method(
                &self.video,
                "ended",
                "(Ljava/lang/String;)V",
                &[JValue::Object(&watch)],
            )?;
            Ok(())
        });
    }
}

/// `void video(Object sink)`: who gets the pictures of a watched screen.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_video<'a>(
    env: JNIEnv<'a>,
    _class: JClass<'a>,
    sink: JObject<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        let video = JavaVideo {
            vm: env.get_java_vm()?,
            video: env.new_global_ref(&sink)?,
        };
        ENGINE.set_video_sink(Arc::new(video));
        Ok(())
    }));
}

/// `PortalShow` in Java: this phone's own screen, for a device that watches it.
struct JavaPhone {
    vm: JavaVM,
    show: GlobalRef,
}

impl JavaPhone {
    fn tell(&self, name: &str, sig: &str, args: &[JValue]) {
        let _ = in_java(&self.vm, |env| env.call_method(&self.show, name, sig, args).map(|_| ()));
    }
}

impl Phone for JavaPhone {
    fn size(&self) -> (u32, u32) {
        let both = in_java(&self.vm, |env| env.call_method(&self.show, "size", "()J", &[])?.j()).unwrap_or(0);
        ((both >> 32) as u32, both as u32)
    }

    fn begin(&self, watch: u32, max_width: u32, fps: u32, bitrate: u32) -> bool {
        let args = [watch, max_width, fps, bitrate].map(|n| JValue::Int(n as i32));
        in_java(&self.vm, |env| env.call_method(&self.show, "begin", "(IIII)Z", &args)?.z()).unwrap_or(false)
    }

    fn want(&self, watch: u32, key: bool) {
        self.tell("want", "(IZ)V", &[JValue::Int(watch as i32), JValue::Bool(u8::from(key))]);
    }

    fn bitrate(&self, watch: u32, bps: u32) {
        self.tell("bitrate", "(II)V", &[JValue::Int(watch as i32), JValue::Int(bps as i32)]);
    }

    fn end(&self, watch: u32) {
        self.tell("end", "(I)V", &[JValue::Int(watch as i32)]);
    }

    fn hand(&self, kind: i32, a: i32, b: i32, text: &str) -> bool {
        in_java(&self.vm, |env| {
            let text = env.new_string(text)?;
            let args = [JValue::Int(kind), JValue::Int(a), JValue::Int(b), JValue::Object(&text)];
            env.call_method(&self.show, "hand", "(IIILjava/lang/String;)Z", &args)?.z()
        })
        .unwrap_or(false)
    }
}

/// `void show(PortalShow show)`: who shows this phone's screen. Before `start`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_show<'a>(
    env: JNIEnv<'a>,
    _class: JClass<'a>,
    show: JObject<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        let phone = JavaPhone {
            vm: env.get_java_vm()?,
            show: env.new_global_ref(&show)?,
        };
        ENGINE.set_phone(Arc::new(phone));
        Ok(())
    }));
}

fn strings<'a>(env: &mut JNIEnv<'a>, paths: &[PathBuf]) -> jni::errors::Result<JObjectArray<'a>> {
    let none = JObject::null();
    let all = env.new_object_array(paths.len() as i32, "java/lang/String", &none)?;
    for (i, path) in paths.iter().enumerate() {
        let one = env.new_string(path.to_string_lossy())?;
        env.set_object_array_element(&all, i as i32, &one)?;
        env.delete_local_ref(one)?;
    }
    Ok(all)
}

/// `PortalOwnFiles` in Java: this phone's storage.
struct JavaFiles {
    vm: JavaVM,
    files: GlobalRef,
}

impl Files for JavaFiles {
    fn volumes(&self) -> Vec<(String, PathBuf)> {
        let all = in_java(&self.vm, |env| {
            let got = env.call_method(&self.files, "volumes", "()[Ljava/lang/String;", &[])?.l()?;
            let got = JObjectArray::from(got);
            let long = env.get_array_length(&got)?;
            let mut all = Vec::new();
            // Name, path, name, path. At most a handful, so the frame's sixteen references are enough with these freed.
            for i in 0..long {
                let one = JString::from(env.get_object_array_element(&got, i)?);
                all.push(text(env, &one)?);
                env.delete_local_ref(one)?;
            }
            Ok(all)
        })
        .unwrap_or_default();
        all.chunks_exact(2).map(|two| (two[0].clone(), PathBuf::from(&two[1]))).collect()
    }

    fn picture(&self, path: &Path, side: u16) -> Option<Vec<u8>> {
        in_java(&self.vm, |env| {
            let path = env.new_string(path.to_string_lossy())?;
            let args = [JValue::Object(&path), JValue::Int(i32::from(side))];
            let got = env.call_method(&self.files, "picture", "(Ljava/lang/String;I)[B", &args)?.l()?;
            if got.is_null() { Ok(None) } else { env.convert_byte_array(JByteArray::from(got)).map(Some) }
        })
        .ok()
        .flatten()
    }

    fn open(&self, path: &Path) -> bool {
        in_java(&self.vm, |env| {
            let path = env.new_string(path.to_string_lossy())?;
            env.call_method(&self.files, "open", "(Ljava/lang/String;)Z", &[JValue::Object(&path)])?.z()
        })
        .unwrap_or(false)
    }

    fn share(&self, paths: &[PathBuf]) -> Option<bool> {
        let said = in_java(&self.vm, |env| {
            let all = strings(env, paths)?;
            env.call_method(&self.files, "share", "([Ljava/lang/String;)I", &[JValue::Object(&all)])?.i()
        });
        // `PortalOwnFiles.OPENED` and `NOT_IN_FRONT`.
        match said {
            Ok(1) => Some(true),
            Ok(2) => Some(false),
            _ => None,
        }
    }

    fn changed(&self, paths: &[PathBuf]) {
        let _ = in_java(&self.vm, |env| {
            let all = strings(env, paths)?;
            env.call_method(&self.files, "changed", "([Ljava/lang/String;)V", &[JValue::Object(&all)])?;
            Ok(())
        });
    }
}

/// `void files(PortalOwnFiles files)`: who reaches this phone's own files. Before `start`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_files<'a>(
    env: JNIEnv<'a>,
    _class: JClass<'a>,
    files: JObject<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        let files = JavaFiles {
            vm: env.get_java_vm()?,
            files: env.new_global_ref(&files)?,
        };
        ENGINE.set_files(Arc::new(files));
        Ok(())
    }));
}

/// `void machine(String id, String install)`: which app on which phone this is. Before `start`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_machine<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    id: JString<'a>,
    install: JString<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        ENGINE.set_machine(text(&mut env, &id)?, text(&mut env, &install)?);
        Ok(())
    }));
}

/// `void shown(int watch, byte[] data, byte[] headers, long timeUs, boolean key, int width, int height)`: one picture.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_shown<'a>(
    env: JNIEnv<'a>,
    _class: JClass<'a>,
    watch: jint,
    data: JByteArray<'a>,
    headers: JByteArray<'a>,
    time_us: jlong,
    key: jboolean,
    width: jint,
    height: jint,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        SHELF.put(Made {
            watch: watch as u32,
            key: key != 0,
            time_us: time_us as u64,
            size: (width as u32, height as u32),
            headers: env.convert_byte_array(&headers)?,
            data: env.convert_byte_array(&data)?,
        });
        Ok(())
    }));
}

/// `void unshown(int watch)`: the owner or the system stopped it.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_unshown<'a>(
    _env: JNIEnv<'a>,
    _class: JClass<'a>,
    watch: jint,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| SHELF.stopped(watch as u32)));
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

/// The app's own folder for files. Joy Creator, which is the same app, reads what the shared folders did there (`GoneHome.java`); the
/// engine's own folder lies elsewhere.
fn app_files(env: &mut JNIEnv, context: &JObject) -> jni::errors::Result<PathBuf> {
    let dir = env.call_method(context, "getFilesDir", "()Ljava/io/File;", &[])?.l()?;
    let path = env.call_method(&dir, "getAbsolutePath", "()Ljava/lang/String;", &[])?.l()?;
    Ok(PathBuf::from(text(env, &JString::from(path))?))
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
        // Without it Joy Creator only waits longer, so it is no reason not to start.
        let record = app_files(&mut env, &context).ok().map(|f| f.join("joyportal"));
        let _ = env.exception_clear();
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
        Ok(ENGINE.start(data, receive, name, Box::new(vault), events, record))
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

/// `void wallpaper(byte[] jpeg)`: this phone's small picture; empty takes it away. A bad one is ignored.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_wallpaper<'a>(
    env: JNIEnv<'a>,
    _class: JClass<'a>,
    jpeg: JByteArray<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<()> {
        // The length is looked at first, so that a huge array is never copied.
        if !jpeg.is_null() && env.get_array_length(&jpeg)? as usize <= WALL_MAX {
            ENGINE.wallpaper(env.convert_byte_array(&jpeg)?);
        }
        Ok(())
    }));
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
}

/// `void power(boolean plugged, int charge)`: charger and charge; -1 when the charge is not known.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_power<'a>(
    _env: JNIEnv<'a>,
    _class: JClass<'a>,
    plugged: jboolean,
    charge: jint,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| ENGINE.power(plugged != 0, charge)));
}

/// `void stop()`.
#[unsafe(no_mangle)]
pub extern "system" fn Java_cc_joycreator_portal_PortalNative_stop<'a>(
    _env: JNIEnv<'a>,
    _class: JClass<'a>,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| ENGINE.stop()));
}

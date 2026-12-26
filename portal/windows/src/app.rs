//! The window, the tray icon and the bridge to the page.

use crate::win;
use joy_portal::engine::{make_engine, Engine, EventFn};
use joy_portal::page;
use joy_portal::real::Setup;
use serde_json::{json, Value};
use std::borrow::Cow;
use std::error::Error;
use std::hash::{Hash, Hasher};
use std::path::PathBuf;
use std::sync::Arc;
use tao::dpi::LogicalSize;
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopProxy};
use tao::window::{Icon, Window, WindowBuilder};
use tray_icon::menu::{Menu, MenuEvent, MenuItem};
use tray_icon::{MouseButton, TrayIconBuilder, TrayIconEvent};
use wry::{DragDropEvent, WebContext, WebViewBuilder};

enum Msg {
    Script(String),
    Request(String),
    Menu(String),
    Open,
}

const PAGE_URL: &str = "http://portal.localhost/";

/// `window.<name>(<value>)`, with the value safely written as script.
fn call(name: &str, value: &Value) -> String {
    format!("window.{name}&&window.{name}({value})")
}

/// A round gradient ring, pink to violet to blue.
fn ring(size: u32) -> Vec<u8> {
    let stops = [
        [255.0, 79.0, 154.0],
        [177.0, 77.0, 255.0],
        [56.0, 200.0, 255.0],
    ];
    let half = size as f32 / 2.0;
    let mut out = Vec::with_capacity((size * size * 4) as usize);
    for y in 0..size {
        for x in 0..size {
            let (dx, dy) = (x as f32 + 0.5 - half, y as f32 + 0.5 - half);
            let d = (dx * dx + dy * dy).sqrt() / half;
            let t = (x + y) as f32 / (2.0 * size as f32) * 2.0;
            let (a, b) = (stops[t as usize % 2], stops[t as usize % 2 + 1]);
            for i in 0..3 {
                out.push((a[i] + (b[i] - a[i]) * t.fract()) as u8);
            }
            out.push(if (0.5..=0.96).contains(&d) { 255 } else { 0 });
        }
    }
    out
}

/// Runs one request from the page and gives back the reply to send.
fn answer(engine: &dyn Engine, id: &Value, cmd: &str, args: Value) -> String {
    let reply = engine.command(&json!({"cmd": cmd, "args": args}).to_string());
    with_id(id, serde_json::from_str(&reply).unwrap_or(Value::Null))
}

fn with_id(id: &Value, mut reply: Value) -> String {
    if !reply.is_object() {
        reply = json!({"ok": false, "error": "The engine gave no answer."});
    }
    reply["id"] = id.clone();
    call("__portalReply", &reply)
}

/// Handles one request. The pickers run on their own thread so the window
/// keeps drawing while they are open.
fn request(text: &str, engine: &Arc<dyn Engine>, proxy: &EventLoopProxy<Msg>) {
    let Ok(msg) = serde_json::from_str::<Value>(text) else {
        return;
    };
    let id = msg["id"].clone();
    let cmd = msg["cmd"].as_str().unwrap_or_default().to_string();
    let args = msg["args"].clone();
    let send = |script| {
        let _ = proxy.send_event(Msg::Script(script));
    };
    match cmd.as_str() {
        "startup" => {
            let changed = match args["on"].as_bool() {
                Some(on) => win::set_starts_with_windows(on),
                None => Ok(()),
            };
            send(with_id(
                &id,
                match changed {
                    Ok(()) => json!({"ok": true, "data": {"on": win::starts_with_windows()}}),
                    Err(e) => {
                        json!({"ok": false, "error": format!("Windows would not save that: {e}")})
                    }
                },
            ));
        }
        "open_folder" => {
            let reply = answer_value(&**engine, &cmd, args);
            let shown = open_arrived(&reply["data"]["open"]);
            send(with_id(
                &id,
                match shown {
                    Ok(()) => reply,
                    Err(e) => json!({"ok": false, "error": e}),
                },
            ));
        }
        "pick_folder" | "pick_send" | "pick_share" => {
            let (engine, proxy) = (engine.clone(), proxy.clone());
            std::thread::spawn(move || {
                let dialog = rfd::FileDialog::new();
                let text = |p: PathBuf| p.to_string_lossy().into_owned();
                let script = if cmd == "pick_share" {
                    match dialog.pick_folder() {
                        Some(p) => answer(&*engine, &id, "share_add", json!({"path": text(p)})),
                        None => with_id(&id, json!({"ok": true, "data": null})),
                    }
                } else if cmd == "pick_folder" {
                    let args = dialog
                        .pick_folder()
                        .map_or(json!({}), |p| json!({"path": text(p)}));
                    answer(&*engine, &id, "receive_folder", args)
                } else {
                    let picked = if args["folder"].as_bool() == Some(true) {
                        dialog.pick_folder().map(|p| vec![p])
                    } else {
                        dialog.pick_files()
                    };
                    match picked {
                        Some(paths) => {
                            let paths: Vec<String> = paths.into_iter().map(text).collect();
                            let args = json!({"to": args["to"], "paths": paths});
                            answer(&*engine, &id, "send_files", args)
                        }
                        None => with_id(&id, json!({"ok": true, "data": {}})),
                    }
                };
                let _ = proxy.send_event(Msg::Script(script));
            });
        }
        _ => send(answer(&**engine, &id, &cmd, args)),
    }
}

fn answer_value(engine: &dyn Engine, cmd: &str, args: Value) -> Value {
    serde_json::from_str(&engine.command(&json!({"cmd": cmd, "args": args}).to_string()))
        .unwrap_or_default()
}

/// Opens Explorer on what arrived. A dry run only reports it.
fn open_arrived(open: &Value) -> Result<(), String> {
    let folder = open["folder"].as_str().ok_or("That folder is not known.")?;
    if Setup::from_env().dry {
        return Ok(());
    }
    let mut explorer = std::process::Command::new("explorer");
    match open["file"].as_str() {
        Some(file) => {
            use std::os::windows::process::CommandExt;
            explorer.raw_arg(format!("/select,\"{file}\""));
        }
        None => {
            std::fs::create_dir_all(folder).map_err(|_| "That folder cannot be opened.")?;
            explorer.arg(folder);
        }
    }
    explorer
        .spawn()
        .map(|_| ())
        .map_err(|_| "Explorer did not start.".into())
}

fn open_receive_folder(engine: &dyn Engine) {
    let reply = engine.command(r#"{"cmd":"receive_folder","args":{}}"#);
    let Ok(reply) = serde_json::from_str::<Value>(&reply) else {
        return;
    };
    if let Some(path) = reply["data"]["path"].as_str().map(PathBuf::from) {
        if path.is_absolute() && std::fs::create_dir_all(&path).is_ok() {
            let _ = std::process::Command::new("explorer").arg(&path).spawn();
        }
    }
}

fn show(window: &Window) {
    window.set_visible(true);
    window.set_minimized(false);
    window.set_focus();
}

fn drag_script(event: DragDropEvent) -> Option<String> {
    let text = |paths: Vec<PathBuf>| -> Vec<String> {
        paths
            .iter()
            .map(|p| p.to_string_lossy().into_owned())
            .collect()
    };
    let value = match event {
        DragDropEvent::Enter { paths, position } => {
            json!({"type": "enter", "x": position.0, "y": position.1, "paths": text(paths)})
        }
        DragDropEvent::Over { position } => {
            json!({"type": "over", "x": position.0, "y": position.1})
        }
        DragDropEvent::Drop { paths, position } => {
            json!({"type": "drop", "x": position.0, "y": position.1, "paths": text(paths)})
        }
        DragDropEvent::Leave => json!({"type": "leave"}),
        _ => return None,
    };
    Some(call("__portalDrag", &value))
}

pub fn run() -> Result<(), Box<dyn Error>> {
    let event_loop = EventLoopBuilder::<Msg>::with_user_event().build();
    let proxy = event_loop.create_proxy();

    let opener = proxy.clone();
    let data = Setup::from_env().data;
    let other = if std::env::var_os("JOYPORTAL_DATA").is_some() {
        let mut h = std::hash::DefaultHasher::new();
        data.hash(&mut h);
        format!(".{:x}", h.finish())
    } else {
        String::new()
    };
    if win::single_instance(&other, move || {
        let _ = opener.send_event(Msg::Open);
    })
    .is_none()
    {
        return Ok(());
    }

    let events = proxy.clone();
    let events: EventFn = Arc::new(move |json: String| {
        let _ = events.send_event(Msg::Script(call("__portalEvent", &Value::String(json))));
    });
    let engine = make_engine(events);
    let sleeper = Arc::downgrade(&engine);
    win::on_sleep(move || {
        if let Some(engine) = sleeper.upgrade() {
            engine.sleeping();
        }
    });

    let hidden = std::env::args().any(|a| a == "--hidden");
    let window = WindowBuilder::new()
        .with_title("Joy Portal")
        .with_inner_size(LogicalSize::new(620.0, 760.0))
        .with_min_inner_size(LogicalSize::new(360.0, 480.0))
        .with_window_icon(Icon::from_rgba(ring(64), 64, 64).ok())
        .with_visible(!hidden)
        .build(&event_loop)?;

    let mut context = WebContext::new(Some(data.join("webview")));
    let ipc = proxy.clone();
    let drag = proxy.clone();
    let webview = WebViewBuilder::new_with_web_context(&mut context)
        .with_custom_protocol("portal".into(), |_, _| {
            wry::http::Response::builder()
                .header("Content-Type", "text/html; charset=utf-8")
                .body(Cow::Owned(page::html().into_bytes()))
                .unwrap_or_default()
        })
        .with_url("portal://localhost/")
        .with_background_color((7, 6, 12, 255))
        // Our own page only, and only it may talk to the program.
        .with_navigation_handler(|url| url.starts_with(PAGE_URL))
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .with_ipc_handler(move |req| {
            if req.uri().to_string().starts_with(PAGE_URL) {
                let _ = ipc.send_event(Msg::Request(req.into_body()));
            }
        })
        .with_drag_drop_handler(move |event| {
            if let Some(script) = drag_script(event) {
                let _ = drag.send_event(Msg::Script(script));
            }
            true
        })
        .build(&window)?;

    let menu = Menu::new();
    menu.append(&MenuItem::with_id("open", "Open", true, None))?;
    menu.append(&MenuItem::with_id("folder", "Receive folder", true, None))?;
    menu.append(&MenuItem::with_id("quit", "Quit", true, None))?;
    let menu_proxy = proxy.clone();
    MenuEvent::set_event_handler(Some(move |e: MenuEvent| {
        let _ = menu_proxy.send_event(Msg::Menu(e.id.0));
    }));
    let click = proxy.clone();
    TrayIconEvent::set_event_handler(Some(move |e| {
        if let TrayIconEvent::DoubleClick {
            button: MouseButton::Left,
            ..
        } = e
        {
            let _ = click.send_event(Msg::Open);
        }
    }));
    let mut tray = Some(
        TrayIconBuilder::new()
            .with_tooltip("Joy Portal")
            .with_icon(tray_icon::Icon::from_rgba(ring(32), 32, 32)?)
            .with_menu(Box::new(menu))
            .with_menu_on_left_click(false)
            .build()?,
    );

    event_loop.run(move |event, _, flow| {
        *flow = ControlFlow::Wait;
        match event {
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => {
                // Leaving the window leaves the pairing screen.
                engine.command(r#"{"cmd":"pair_close"}"#);
                let _ = webview.evaluate_script("window.__portalHidden&&window.__portalHidden()");
                window.set_visible(false);
            }
            Event::UserEvent(Msg::Script(script)) => {
                let _ = webview.evaluate_script(&script);
            }
            Event::UserEvent(Msg::Request(text)) => request(&text, &engine, &proxy),
            Event::UserEvent(Msg::Open) => show(&window),
            Event::UserEvent(Msg::Menu(id)) => match id.as_str() {
                "open" => show(&window),
                "folder" => open_receive_folder(&*engine),
                "quit" => {
                    tray.take();
                    engine.shut_down();
                    *flow = ControlFlow::Exit;
                }
                _ => {}
            },
            _ => {}
        }
    })
}

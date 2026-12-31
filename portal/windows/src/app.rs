//! The windows (Shelf, the edge strip, another computer's screen), the tray icon and the bridge to the page.

use crate::dragpause::{Drag, DragPause};
use crate::power;
use crate::hotkey::Hotkey;
use crate::crossing::Crossing;
use crate::{shell, win};
use joy_portal::engine::{make_engine, Engine, EventFn};
use joy_portal::feed::Feed;
use joy_portal::page;
use joy_portal::real::Setup;
use joy_portal::seen::{Seen, Tell};
use joy_portal::strip::{self, Mode};
use serde_json::{json, Value};
use std::borrow::Cow;
use std::error::Error;
use std::hash::{Hash, Hasher};
use std::path::PathBuf;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tao::dpi::LogicalSize;
use tao::event::{Event, StartCause, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopProxy, EventLoopWindowTarget};
use tao::monitor::MonitorHandle;
use tao::platform::windows::{MonitorHandleExtWindows, WindowBuilderExtWindows, WindowExtWindows};
use tao::window::{Fullscreen, Icon, Window, WindowBuilder};
use tray_icon::menu::{CheckMenuItem, Menu, MenuEvent, MenuItem};
use tray_icon::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use wry::{DragDropEvent, WebContext, WebView, WebViewBuilder, WebViewBuilderExtWindows};

/// Which page a request came from.
#[derive(Clone, Copy, PartialEq, Eq)]
pub(crate) enum Page {
    Strip,
    Main,
    Far,
    /// Devices round the pointer, opened by its shortcut.
    Halo,
    /// The notice of who has the mouse. It asks for nothing.
    Notice,
}

pub(crate) enum Msg {
    /// For both pages.
    Event(String),
    Script(Page, String),
    /// Another own device sees this screen or hears its sound: the line, and whose color.
    Seen(String, String),
    /// Files were dropped onto a page, there.
    Dropped(Page, Vec<PathBuf>, (i32, i32)),
    Request(Page, String),
    Menu(String),
    Open,
    /// A press is being taken for another device, or no longer.
    Listen(bool),
    /// Halo's shortcut was pressed.
    Halo,
    /// Something dragged has paused, or that drag is over.
    Drag(Drag),
    /// What the engine told that crossing needs.
    Cross(Value),
}

const PAGE_URL: &str = "http://portal.localhost/";
/// How often the strip looks whether a program covers its screen.
const LOOK: Duration = Duration::from_millis(700);
/// How many starts the strip shows itself, so that it can be found.
const HINTS: u32 = 3;
const HINT_FOR: Duration = Duration::from_secs(12);

/// `window.<name>(<value>)`, with the value safely written as script.
pub(crate) fn call(name: &str, value: &Value) -> String {
    format!("window.{name}&&window.{name}({value})")
}

fn event(name: &str, data: Value) -> String {
    call(
        "__portalEvent",
        &Value::String(json!({"name": name, "data": data}).to_string()),
    )
}

pub(crate) fn reply_of(engine: &dyn Engine, cmd: &str, args: Value) -> Value {
    serde_json::from_str(&engine.command(&json!({"cmd": cmd, "args": args}).to_string()))
        .unwrap_or_default()
}

fn with_id(id: &Value, mut reply: Value) -> String {
    if !reply.is_object() {
        reply = json!({"ok": false, "error": "The engine gave no answer."});
    }
    reply["id"] = id.clone();
    call("__portalReply", &reply)
}

fn answer(engine: &dyn Engine, id: &Value, cmd: &str, args: Value) -> String {
    with_id(id, reply_of(engine, cmd, args))
}

/// Handles the requests the engine can answer. The pickers run on their own
/// thread so the window keeps drawing while they are open.
fn request(msg: &Value, page: Page, engine: &Arc<dyn Engine>, proxy: &EventLoopProxy<Msg>, window: isize) {
    let id = msg["id"].clone();
    let cmd = msg["cmd"].as_str().unwrap_or_default().to_string();
    let args = msg["args"].clone();
    let send = |script| {
        let _ = proxy.send_event(Msg::Script(page, script));
    };
    match cmd.as_str() {
        "startup" => {
            let changed = match args["on"].as_bool() {
                Some(on) if !Setup::from_env().dry => win::set_starts_with_windows(on),
                _ => Ok(()),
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
        "firewall_note" => {
            let proxy = proxy.clone();
            std::thread::spawn(move || {
                let show = firewall_note_due(&Setup::from_env().data);
                let script = with_id(&id, json!({"ok": true, "data": {"show": show}}));
                let _ = proxy.send_event(Msg::Script(page, script));
            });
        }
        "firewall_noted" => {
            let data = Setup::from_env().data;
            let _ = std::fs::create_dir_all(&data);
            let _ = std::fs::write(data.join("told-firewall"), "");
            send(with_id(&id, json!({"ok": true, "data": {}})));
        }
        // What arrived, or a folder kept the same.
        "open_folder" | "folder_show" => {
            let reply = reply_of(&**engine, &cmd, args);
            let shown = open_arrived(&reply["data"]["open"]);
            send(with_id(
                &id,
                match shown {
                    Ok(()) => reply,
                    Err(e) => json!({"ok": false, "error": e}),
                },
            ));
        }
        // Only which folder: what is done with it is another command.
        "pick_place" => {
            let proxy = proxy.clone();
            std::thread::spawn(move || {
                let path = rfd::FileDialog::new().pick_folder().map(|p| p.to_string_lossy().into_owned());
                let script = with_id(&id, json!({"ok": true, "data": {"path": path}}));
                let _ = proxy.send_event(Msg::Script(page, script));
            });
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
                let _ = proxy.send_event(Msg::Script(page, script));
            });
        }
        // It reaches his other devices, so Windows asks first that it is him.
        "forget" if args["everywhere"].as_bool() == Some(true) && !Setup::from_env().dry => {
            let (engine, proxy) = (engine.clone(), proxy.clone());
            std::thread::spawn(move || {
                let script = if win::surely_him(window as _, "Joy Portal takes this device off all your devices.") {
                    answer(&*engine, &id, &cmd, args)
                } else {
                    with_id(&id, json!({"ok": false, "error": "Nothing was removed."}))
                };
                let _ = proxy.send_event(Msg::Script(page, script));
            });
        }
        // The first look walks his folders: the window keeps drawing meanwhile.
        files if files.starts_with("files_") => {
            let (engine, proxy) = (engine.clone(), proxy.clone());
            std::thread::spawn(move || {
                let script = answer(&*engine, &id, &cmd, args);
                let _ = proxy.send_event(Msg::Script(page, script));
            });
        }
        _ => send(answer(&**engine, &id, &cmd, args)),
    }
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

/// What was dropped, with the ticket the file pages need for it.
fn drop_script(engine: &dyn Engine, paths: Vec<PathBuf>, (x, y): (i32, i32)) -> String {
    let named: Vec<String> = paths.iter().map(|p| p.to_string_lossy().into_owned()).collect();
    let mut value = json!({"type": "drop", "x": x, "y": y, "paths": named});
    if let Some(ticket) = engine.drop_ticket(paths) {
        value["ticket"] = json!(ticket);
    }
    call("__portalDrag", &value)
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
        DragDropEvent::Leave => json!({"type": "leave"}),
        _ => return None,
    };
    Some(call("__portalDrag", &value))
}

fn serve(req: wry::http::Request<Vec<u8>>) -> wry::http::Response<Cow<'static, [u8]>> {
    let (status, kind, body) = match page::file(req.uri().path()) {
        Some((kind, body)) => (200, kind, body),
        None => (404, "text/plain", Vec::new()),
    };
    response(status, kind, body)
}

fn response(status: u16, kind: &str, body: Vec<u8>) -> wry::http::Response<Cow<'static, [u8]>> {
    wry::http::Response::builder()
        .status(status)
        .header("Content-Type", kind)
        .body(Cow::Owned(body))
        .unwrap_or_default()
}

/// Test only: lets a test drive the pages. Never in the owner's copy.
fn browser_args() -> Option<String> {
    let port: u16 = std::env::var("JOYPORTAL_DEBUG_PORT").ok()?.parse().ok()?;
    Setup::from_env().dry.then(|| {
        format!("--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection --remote-debugging-port={port} --remote-allow-origins=*")
    })
}

fn webview(
    window: &Window,
    context: &mut WebContext,
    proxy: &EventLoopProxy<Msg>,
    page: Page,
    feed: &Arc<Feed>,
    path: &str,
) -> Result<WebView, wry::Error> {
    let ipc = proxy.clone();
    let drag = proxy.clone();
    let feed = feed.clone();
    let mut builder = WebViewBuilder::new_with_web_context(context)
        .with_asynchronous_custom_protocol("portal".into(), move |_, req, responder| {
            let watch = req.uri().query().and_then(|q| q.strip_prefix("watch="));
            match watch.filter(|_| page == Page::Far && req.uri().path() == "/video") {
                Some(watch) => feed.take(
                    watch,
                    Box::new(move |bytes| {
                        responder.respond(response(200, "application/octet-stream", bytes));
                    }),
                ),
                // A small picture of one of his files, for his own pages; read off this thread.
                None if page != Page::Far && req.uri().path().starts_with("/preview/") => {
                    std::thread::spawn(move || {
                        let name = req.uri().path().trim_start_matches("/preview/");
                        let engine = Setup::from_env().data.join("engine");
                        responder.respond(match joyportal_engine::preview(&engine, name) {
                            Some((bytes, kind)) => response(200, kind, bytes),
                            None => response(404, "text/plain", Vec::new()),
                        });
                    });
                }
                None => responder.respond(serve(req)),
            }
        })
        .with_url(format!("portal://localhost/{path}"))
        .with_focused(page == Page::Far)
        // Keys go to the other computer: the browser's own shortcuts would reload or print the page.
        .with_browser_accelerator_keys(false)
        // Our own page only, and only it may talk to the program.
        .with_navigation_handler(|url| url.starts_with(PAGE_URL))
        .with_new_window_req_handler(|_, _| wry::NewWindowResponse::Deny)
        .with_ipc_handler(move |req| {
            if req.uri().to_string().starts_with(PAGE_URL) {
                let _ = ipc.send_event(Msg::Request(page, req.into_body()));
            }
        })
        .with_drag_drop_handler(move |event| {
            if let DragDropEvent::Drop { paths, position } = event {
                let _ = drag.send_event(Msg::Dropped(page, paths, position));
            } else if let Some(script) = drag_script(event) {
                let _ = drag.send_event(Msg::Script(page, script));
            }
            true
        });
    // Halo is round and has nothing behind it.
    builder = if page == Page::Halo {
        builder.with_transparent(true)
    } else {
        builder.with_background_color((7, 6, 13, 255))
    };
    if let Some(args) = browser_args() {
        builder = builder.with_additional_browser_args(args);
    }
    builder.build(window)
}

/// The small window that says who has the mouse. Hidden until crossing needs it; never takes the keyboard.
fn notice(
    target: &EventLoopWindowTarget<Msg>,
    context: &mut WebContext,
    proxy: &EventLoopProxy<Msg>,
    feed: &Arc<Feed>,
) -> Option<(WebView, Window)> {
    let window = WindowBuilder::new()
        .with_title("Joy Portal notice")
        .with_decorations(false)
        .with_undecorated_shadow(false)
        .with_resizable(false)
        .with_always_on_top(true)
        .with_skip_taskbar(true)
        .with_focused(false)
        .with_visible(false)
        .build(target)
        .ok()?;
    shell::never_focus(window.hwnd());
    let view = webview(&window, context, proxy, Page::Notice, feed, "cross").ok()?;
    Some((view, window))
}

/// The window that shows another computer's screen.
struct Far {
    window: Window,
    view: WebView,
    to: String,
    /// The watch the page opened last, to be ended if the window goes without saying.
    watch: Option<String>,
}

impl Far {
    fn open(
        target: &EventLoopWindowTarget<Msg>,
        context: &mut WebContext,
        proxy: &EventLoopProxy<Msg>,
        feed: &Arc<Feed>,
        to: &str,
    ) -> Result<Self, String> {
        let window = WindowBuilder::new()
            .with_title("Joy Portal, far screen")
            .with_inner_size(LogicalSize::new(1180.0, 760.0))
            .with_min_inner_size(LogicalSize::new(480.0, 360.0))
            .with_window_icon(Icon::from_rgba(crate::ring::ring(64), 64, 64).ok())
            .with_theme(Some(tao::window::Theme::Dark))
            .build(target)
            .map_err(|_| "A window for that screen could not be opened.")?;
        let view = webview(&window, context, proxy, Page::Far, feed, &format!("far#to={to}"))
            .map_err(|_| "A window for that screen could not be opened.")?;
        Ok(Self {
            window,
            view,
            to: to.to_owned(),
            watch: None,
        })
    }

    /// Ends the watch and lets go of anything held there.
    fn close(self, engine: &dyn Engine) {
        if let Some(watch) = &self.watch {
            reply_of(engine, "watch_stop", json!({"watch": watch}));
        }
        reply_of(engine, "input", json!({"to": self.to, "ev": [{"t": "letgo"}]}));
        reply_of(engine, "pen", json!({"to": self.to, "leave": true}));
    }
}

struct Strip {
    /// The window and its page: there only while Edge is chosen.
    ui: Option<(WebView, Window)>,
    config: strip::Config,
    mode: Mode,
    data: PathBuf,
    /// Where it was last put; `None` while hidden.
    at: Option<Option<strip::Rect>>,
}

impl Strip {
    fn monitor(&self) -> Option<MonitorHandle> {
        let window = &self.ui.as_ref()?.1;
        window
            .available_monitors()
            .find(|m| !self.config.screen.is_empty() && m.name().as_deref() == Some(&self.config.screen))
            .or_else(|| window.primary_monitor())
            .or_else(|| window.available_monitors().next())
    }

    /// Makes the window when Edge is chosen and takes it away when not.
    fn build(
        &mut self,
        target: &EventLoopWindowTarget<Msg>,
        context: &mut WebContext,
        proxy: &EventLoopProxy<Msg>,
        feed: &Arc<Feed>,
    ) {
        if !self.config.on {
            self.ui = None;
            self.at = None;
            self.mode = Mode::Rest;
        } else if self.ui.is_none() {
            let Ok(window) = WindowBuilder::new()
                .with_title("Joy Portal edge")
                .with_decorations(false)
                .with_undecorated_shadow(false)
                .with_resizable(false)
                .with_always_on_top(true)
                .with_skip_taskbar(true)
                .with_focused(false)
                .with_visible(false)
                .build(target)
            else {
                return;
            };
            shell::never_focus(window.hwnd());
            if let Ok(view) = webview(&window, context, proxy, Page::Strip, feed, "edge") {
                self.ui = Some((view, window));
            }
        }
    }

    /// Puts it where it belongs, or hides it when a program covers the screen.
    fn settle(&mut self) {
        let rect = self.monitor().and_then(|m| {
            let handle = m.hmonitor();
            // Someone dragging onto it, or using it, is not hidden from.
            if self.mode == Mode::Rest && shell::covered(handle) {
                return None;
            }
            let work = shell::work_area(handle)?;
            Some(strip::rect(work, m.scale_factor(), self.config.left, self.mode))
        });
        if self.at != Some(rect) {
            self.at = Some(rect);
            if let Some((_, window)) = &self.ui {
                shell::place(window.hwnd(), rect);
            }
        }
    }

    /// Turned on and not yet found a few times: it shows itself.
    fn introduce(&mut self, times: u32) -> bool {
        if !self.config.on || self.config.hinted >= times {
            return false;
        }
        self.config.hinted += 1;
        self.config.save(&self.data);
        self.mode = Mode::Hint;
        self.say(&event("strip_mode", json!({"mode": "hint"})));
        true
    }

    fn say(&self, script: &str) {
        if let Some((view, _)) = &self.ui {
            let _ = view.evaluate_script(script);
        }
    }
}

/// Devices round the pointer. There only while it is the chosen way of opening.
#[derive(Default)]
struct Halo {
    ui: Option<(WebView, Window)>,
    key: Option<Hotkey>,
    /// Watches for a dragged thing that pauses.
    drag: Option<DragPause>,
    /// Open because of that, not by the shortcut.
    by_drag: bool,
    /// Another program has the shortcut.
    taken: bool,
    shown: bool,
}

/// The side of Halo's window at 100 percent scaling.
const HALO_SIDE: f64 = 640.0;

impl Halo {
    fn choose(
        &mut self,
        on: bool,
        target: &EventLoopWindowTarget<Msg>,
        context: &mut WebContext,
        proxy: &EventLoopProxy<Msg>,
        feed: &Arc<Feed>,
    ) {
        if !on {
            *self = Self::default();
            return;
        }
        if self.key.is_none() {
            let pressed = proxy.clone();
            self.key = Hotkey::register(move || {
                let _ = pressed.send_event(Msg::Halo);
            });
        }
        self.taken = self.key.is_none();
        if self.drag.is_none() {
            let paused = proxy.clone();
            self.drag = DragPause::start(move |d| {
                let _ = paused.send_event(Msg::Drag(d));
            });
        }
        if self.ui.is_none() {
            let window = WindowBuilder::new()
                .with_title("Joy Portal halo")
                .with_decorations(false)
                .with_undecorated_shadow(false)
                .with_transparent(true)
                .with_resizable(false)
                .with_always_on_top(true)
                .with_skip_taskbar(true)
                .with_focused(false)
                .with_visible(false)
                .build(target);
            if let Ok(window) = window {
                if let Ok(view) = webview(&window, context, proxy, Page::Halo, feed, "halo") {
                    self.ui = Some((view, window));
                }
            }
        }
    }

    /// Opens round the pointer, kept whole on its screen; the shortcut again closes it.
    fn toggle(&mut self) {
        if self.shown {
            return self.hide();
        }
        let Some((view, window)) = &self.ui else {
            return;
        };
        let mut at = windows_sys::Win32::Foundation::POINT { x: 0, y: 0 };
        // SAFETY: a plain read of where the pointer is.
        unsafe { windows_sys::Win32::UI::WindowsAndMessaging::GetCursorPos(&mut at) };
        let holds = |m: &MonitorHandle| {
            let (p, s) = (m.position(), m.size());
            (p.x..p.x + s.width as i32).contains(&at.x) && (p.y..p.y + s.height as i32).contains(&at.y)
        };
        let Some(screen) = window.available_monitors().find(holds).or_else(|| window.primary_monitor())
        else {
            return;
        };
        let Some(work) = shell::work_area(screen.hmonitor()) else {
            return;
        };
        let side = ((HALO_SIDE * screen.scale_factor()).round() as i32).min(work.w).min(work.h);
        let place = strip::Rect {
            x: (at.x - side / 2).clamp(work.x, work.x + work.w - side),
            y: (at.y - side / 2).clamp(work.y, work.y + work.h - side),
            w: side,
            h: side,
        };
        // With a button down a file may be in the hand: taking the keyboard could end the drag.
        let dragging = shell::mouse_held();
        shell::may_activate(window.hwnd(), !dragging);
        shell::place(window.hwnd(), Some(place));
        // A test copy never takes the keyboard from the person at this computer.
        if !dragging && !Setup::from_env().dry {
            // The window library must know it is there, or it will not give it the keyboard.
            window.set_visible(true);
            window.set_focus();
            let _ = view.focus();
        }
        let _ = view.evaluate_script(&event("bloom", json!({})));
        self.shown = true;
    }

    /// A pause opens it where the thing is held. The drag ending elsewhere takes it away again.
    fn drag(&mut self, what: Drag) {
        match what {
            Drag::Paused if !self.shown => {
                self.toggle();
                self.by_drag = self.shown;
            }
            Drag::Over if self.shown && self.by_drag && !self.ui.as_ref().is_some_and(|u| shell::pointer_over(u.1.hwnd())) => {
                self.hide()
            }
            _ => {}
        }
    }

    fn hide(&mut self) {
        self.by_drag = false;
        if let Some((_, window)) = &self.ui {
            window.set_visible(false);
            shell::place(window.hwnd(), None);
        }
        self.shown = false;
    }

    fn say(&self, script: &str) {
        if let Some((view, _)) = &self.ui {
            let _ = view.evaluate_script(script);
        }
    }
}

/// What the pages need to know about this computer's screens and the strip.
fn desk(window: &Window, strip: &Strip, halo: &Halo) -> Value {
    let main = window.primary_monitor().and_then(|m| m.name());
    let screens: Vec<Value> = window
        .available_monitors()
        .map(|m| {
            let (p, s) = (m.position(), m.size());
            json!({"name": m.name().unwrap_or_default(), "x": p.x, "y": p.y, "w": s.width,
                   "h": s.height, "main": m.name() == main})
        })
        .collect();
    json!({"strip": strip.config.json(), "screens": screens, "mode": strip.mode.name(),
           "halo_taken": halo.taken,
           "halo_drag": "Hold a dragged file still for a moment and Halo opens there."})
}

/// Whether to say, once, that Windows may ask about the network. Never when Windows already holds a rule
/// for this exe: then it will not ask.
fn firewall_note_due(data: &std::path::Path) -> bool {
    std::env::var_os("JOYPORTAL_DATA").is_none()
        && !data.join("told-firewall").exists()
        && !std::env::current_exe().is_ok_and(|exe| win::firewall_rule_for(&exe))
}

/// Gives the engine this computer's wallpaper, and again when it changes. It goes to own devices only.
fn keep_wallpaper(engine: std::sync::Weak<dyn Engine>) {
    std::thread::spawn(move || {
        let mut seen = None;
        loop {
            let Some(engine) = engine.upgrade() else {
                return;
            };
            let file = win_host::wallpaper::path();
            let now = file.as_ref().map(|f| (f.clone(), std::fs::metadata(f).and_then(|m| m.modified()).ok()));
            if now != seen {
                let jpeg = file.and_then(|f| win_host::wallpaper::small(&f).ok());
                engine.set_wallpaper(jpeg.unwrap_or_default());
                seen = now;
            }
            drop(engine);
            std::thread::sleep(Duration::from_secs(20));
        }
    });
}

fn show(window: &Window) {
    window.set_visible(true);
    window.set_minimized(false);
    window.set_focus();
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
    // Someone starting to see this screen or hear its sound must never go unseen.
    let seen = std::sync::Mutex::new(Seen::default());
    let events: EventFn = Arc::new(move |json: String| {
        if let Ok(v) = serde_json::from_str::<Value>(&json) {
            let tell = seen.lock().unwrap_or_else(|e| e.into_inner()).take(&v, Instant::now());
            let _ = match tell {
                Some(Tell::Window) => events.send_event(Msg::Open),
                Some(Tell::Line(text, of)) => events.send_event(Msg::Seen(text, of)),
                None => Ok(()),
            };
            if v["name"] == "key_listen" {
                let _ = events.send_event(Msg::Listen(v["data"]["on"] == true));
            }
            if matches!(v["name"].as_str(), Some("devices" | "crossing" | "visited")) {
                let _ = events.send_event(Msg::Cross(v));
            }
        }
        let _ = events.send_event(Msg::Event(call("__portalEvent", &Value::String(json))));
    });
    let engine = make_engine(events);
    let feed = Arc::new(Feed::default());
    engine.set_video_sink(feed.clone());
    keep_wallpaper(Arc::downgrade(&engine));
    power::follow(Arc::downgrade(&engine));
    let sleeper = Arc::downgrade(&engine);
    win::on_sleep(move || {
        if let Some(engine) = sleeper.upgrade() {
            engine.sleeping();
        }
    });

    let hidden = std::env::args().any(|a| a == "--hidden");
    let main = WindowBuilder::new()
        .with_title("Joy Portal")
        .with_inner_size(LogicalSize::new(620.0, 760.0))
        .with_min_inner_size(LogicalSize::new(360.0, 480.0))
        .with_window_icon(Icon::from_rgba(crate::ring::ring(64), 64, 64).ok())
        .with_theme(Some(tao::window::Theme::Dark))
        .with_visible(false)
        .build(&event_loop)?;
    let mut context = WebContext::new(Some(data.join("webview")));
    let main_view = webview(&main, &mut context, &proxy, Page::Main, &feed, "")?;

    let mut strip = Strip {
        ui: None,
        config: strip::Config::load(&data),
        mode: Mode::Rest,
        data: data.clone(),
        at: None,
    };
    strip.build(&event_loop, &mut context, &proxy, &feed);
    let mut hint_until = strip.introduce(HINTS).then(|| Instant::now() + HINT_FOR);
    strip.settle();
    if !hidden {
        show(&main);
    }

    let menu = Menu::new();
    let edge = CheckMenuItem::with_id("strip", "Edge strip", true, strip.config.on, None);
    menu.append(&MenuItem::with_id("open", "Open", true, None))?;
    menu.append(&edge)?;
    menu.append(&MenuItem::with_id("folder", "Receive folder", true, None))?;
    menu.append(&MenuItem::with_id("quit", "Quit", true, None))?;
    let menu_proxy = proxy.clone();
    MenuEvent::set_event_handler(Some(move |e: MenuEvent| {
        let _ = menu_proxy.send_event(Msg::Menu(e.id.0));
    }));
    let click = proxy.clone();
    TrayIconEvent::set_event_handler(Some(move |e| {
        if let TrayIconEvent::Click {
            button: MouseButton::Left,
            button_state: MouseButtonState::Up,
            ..
        } = e
        {
            let _ = click.send_event(Msg::Open);
        }
    }));
    let mut tray = Some(
        TrayIconBuilder::new()
            .with_tooltip("Joy Portal")
            .with_icon(tray_icon::Icon::from_rgba(crate::ring::ring(32), 32, 32)?)
            .with_menu(Box::new(menu))
            .with_menu_on_left_click(false)
            .build()?,
    );

    let mut halo = Halo::default();
    halo.choose(strip.config.halo, &event_loop, &mut context, &proxy, &feed);
    let mut far: Option<Far> = None;
    let mut crossing = Crossing::new(data.clone());
    crossing.notice = notice(&event_loop, &mut context, &proxy, &feed);
    crossing.apply(&engine);
    // Players are heard by Windows' own notices. A dry run reads no real player.
    if !Setup::from_env().dry {
        let told = engine.clone();
        let _ = win_host::media::watch(move || {
            told.command(r#"{"cmd":"playing_changed"}"#);
        });
    }
    let mut before_listening = 0isize;
    event_loop.run(move |event_, target, flow| {
        if *flow != ControlFlow::Exit {
            *flow = ControlFlow::WaitUntil(Instant::now() + LOOK);
        }
        match event_ {
            Event::NewEvents(StartCause::ResumeTimeReached { .. }) => {
                if hint_until.is_some_and(|t| Instant::now() >= t) {
                    hint_until = None;
                    if strip.mode == Mode::Hint {
                        strip.mode = Mode::Rest;
                        strip.say(&event("strip_mode", json!({"mode": "rest"})));
                    }
                }
                strip.settle();
                if crossing.hide_at.is_some_and(|t| Instant::now() >= t) {
                    crossing.hide();
                }
            }
            Event::UserEvent(Msg::Seen(text, of)) => crossing.mention(&text, &of),
            Event::UserEvent(Msg::Cross(v)) => {
                let data = &v["data"];
                let on = data["on"].as_bool() == Some(true);
                let along = data["along"].as_f64().unwrap_or(0.5);
                let side = crossing.config.side.clone();
                match v["name"].as_str() {
                    Some("devices") => crossing.devices(data),
                    Some("crossing") if on => {
                        let text = crossing.there();
                        crossing.show(&side, along, &text, "there", None, None);
                    }
                    Some("crossing") => {
                        crossing.home(along);
                        let until = Some(Instant::now() + Duration::from_millis(900));
                        crossing.show(&side, along, "The mouse is back on this PC.", "home", None, until);
                    }
                    Some("visited") if on => {
                        let who = data["name"].as_str().unwrap_or("Another computer");
                        let text = format!("{who} has your mouse. Open Joy Portal to stop it.");
                        crossing.show("top", 0.5, &text, "visit", data["from"].as_str(), None);
                    }
                    _ => crossing.hide(),
                }
            }
            Event::WindowEvent {
                window_id,
                event: WindowEvent::CloseRequested,
                ..
            } if window_id == main.id() => {
                // Leaving the window leaves the pairing screen; the program stays by the clock.
                engine.command(r#"{"cmd":"pair_close"}"#);
                let _ = main_view.evaluate_script(&event("hidden", json!({})));
                main.set_visible(false);
            }
            Event::WindowEvent {
                window_id,
                event: WindowEvent::CloseRequested,
                ..
            } if far.as_ref().is_some_and(|f| f.window.id() == window_id) => {
                if let Some(f) = far.take() {
                    f.close(&*engine);
                }
            }
            Event::UserEvent(Msg::Halo) => halo.toggle(),
            Event::UserEvent(Msg::Drag(what)) => halo.drag(what),
            Event::WindowEvent {
                window_id,
                event: WindowEvent::Focused(false),
                ..
            } if halo.ui.as_ref().is_some_and(|u| u.1.id() == window_id) => halo.hide(),
            Event::UserEvent(Msg::Event(script)) => {
                halo.say(&script);
                if let Some(f) = &far {
                    let _ = f.view.evaluate_script(&script);
                }
                let _ = main_view.evaluate_script(&script);
                strip.say(&script);
            }
            Event::UserEvent(Msg::Dropped(page, paths, at)) => {
                let _ = proxy.send_event(Msg::Script(page, drop_script(&*engine, paths, at)));
            }
            Event::UserEvent(Msg::Script(page, script)) => match page {
                Page::Notice => {}
                Page::Halo => halo.say(&script),
                Page::Strip => strip.say(&script),
                Page::Main => {
                    let _ = main_view.evaluate_script(&script);
                }
                Page::Far => {
                    if let Some(f) = &far {
                        let _ = f.view.evaluate_script(&script);
                    }
                }
            },
            Event::UserEvent(Msg::Request(page, text)) => {
                let Ok(msg) = serde_json::from_str::<Value>(&text) else {
                    return;
                };
                let id = &msg["id"];
                let args = &msg["args"];
                let ok = |data: Value| with_id(id, json!({"ok": true, "data": data}));
                let reply = match msg["cmd"].as_str().unwrap_or_default() {
                    "desk" => Some(ok(desk(&main, &strip, &halo))),
                    "halo_close" => {
                        halo.hide();
                        Some(ok(json!({})))
                    }
                    // For a test copy only, which presses no real keys.
                    "halo_show" if Setup::from_env().dry => {
                        halo.toggle();
                        Some(ok(json!({"shown": halo.shown})))
                    }
                    "strip" => {
                        if let Some(mode) = args["mode"].as_str().and_then(Mode::named) {
                            strip.mode = mode;
                            hint_until = None;
                            strip.settle();
                        }
                        Some(ok(json!({})))
                    }
                    "hint_seen" => {
                        strip.config.hinted = HINTS;
                        strip.config.save(&strip.data);
                        Some(ok(json!({})))
                    }
                    "strip_config" => {
                        let was = strip.config.on;
                        strip.config.change(args);
                        strip.config.save(&strip.data);
                        strip.build(target, &mut context, &proxy, &feed);
                        if !was && strip.introduce(HINTS) {
                            hint_until = Some(Instant::now() + HINT_FOR);
                        }
                        edge.set_checked(strip.config.on);
                        strip.settle();
                        halo.choose(strip.config.halo, target, &mut context, &proxy, &feed);
                        let now = desk(&main, &strip, &halo);
                        strip.say(&event("desk", now.clone()));
                        Some(ok(now))
                    }
                    "cross_config" => Some(ok(crossing.change(args, &engine))),
                    "far_open" => {
                        let to = args["to"].as_str().unwrap_or_default();
                        // It goes into the page's address: an id is 64 letters and digits, nothing else.
                        let fits = !to.is_empty() && to.bytes().all(|b| b.is_ascii_hexdigit());
                        let same = far.as_ref().is_some_and(|f| f.to == to);
                        let opened = match fits {
                            false => Err("That device is not known.".to_owned()),
                            true if same => Ok(()),
                            true => {
                                if let Some(f) = far.take() {
                                    f.close(&*engine);
                                }
                                Far::open(target, &mut context, &proxy, &feed, to)
                                    .map(|f| far = Some(f))
                            }
                        };
                        if let Some(f) = &far {
                            show(&f.window);
                        }
                        Some(match opened {
                            Ok(()) => ok(json!({})),
                            Err(e) => with_id(id, json!({"ok": false, "error": e})),
                        })
                    }
                    "far_close" => {
                        if let Some(f) = far.take() {
                            f.close(&*engine);
                        }
                        None
                    }
                    "far_full" => {
                        if let Some(f) = &far {
                            let on = args["on"].as_bool() == Some(true);
                            f.window
                                .set_fullscreen(on.then_some(Fullscreen::Borderless(None)));
                        }
                        Some(ok(json!({})))
                    }
                    "watch" if page == Page::Far => {
                        let reply = reply_of(&*engine, "watch", args.clone());
                        if let Some(f) = &mut far {
                            f.watch = reply["data"]["watch"].as_str().map(str::to_owned);
                        }
                        Some(with_id(id, reply))
                    }
                    "open_main" => {
                        show(&main);
                        let _ = main_view.evaluate_script(&event("show", args.clone()));
                        Some(ok(json!({})))
                    }
                    "drag_out" => {
                        // From the Files page any of his files and folders; from elsewhere one that arrived, by name.
                        let (files, why): (Vec<PathBuf>, String) = if args["paths"].is_array() {
                            let found = reply_of(&*engine, "files_drag", json!({"items": args["paths"]}));
                            let list = found["data"]["paths"].as_array().cloned().unwrap_or_default();
                            let why = found["error"].as_str().unwrap_or("That cannot be dragged out.");
                            (list.iter().filter_map(|p| p.as_str().map(PathBuf::from)).collect(), why.to_owned())
                        } else {
                            let found = reply_of(&*engine, "open_folder", args.clone());
                            let file = found["data"]["open"]["file"].as_str().map(PathBuf::from);
                            (file.into_iter().collect(), "That file is no longer where it arrived.".to_owned())
                        };
                        Some(match files {
                            files if files.is_empty() => with_id(id, json!({"ok": false, "error": why})),
                            files if !Setup::from_env().dry => {
                                let window = if page == Page::Strip {
                                    strip.ui.as_ref().map_or(main.hwnd(), |u| u.1.hwnd())
                                } else {
                                    main.hwnd()
                                };
                                match shell::drag_files(window, &files) {
                                    Ok(()) => ok(json!({})),
                                    Err(_) => with_id(id, json!({"ok": false, "error": "Windows could not drag that out."})),
                                }
                            }
                            files => ok(json!({"would_drag": files.iter().map(|f| f.to_string_lossy()).collect::<Vec<_>>()})),
                        })
                    }
                    _ => {
                        request(&msg, page, &engine, &proxy, main.hwnd() as isize);
                        None
                    }
                };
                match (reply, page) {
                    (Some(script), Page::Strip) => strip.say(&script),
                    (Some(script), Page::Main) => {
                        let _ = main_view.evaluate_script(&script);
                    }
                    (Some(script), Page::Far) => {
                        if let Some(f) = &far {
                            let _ = f.view.evaluate_script(&script);
                        }
                    }
                    (Some(script), Page::Halo) => halo.say(&script),
                    (Some(_), Page::Notice) | (None, _) => {}
                }
            }
            // The window comes forward for one press; afterwards the program that was there comes back.
            Event::UserEvent(Msg::Listen(true)) => {
                before_listening = shell::in_front();
                show(&main);
                strip.settle();
            }
            Event::UserEvent(Msg::Listen(false)) => {
                shell::give_back(main.hwnd(), std::mem::take(&mut before_listening));
            }
            Event::UserEvent(Msg::Open) => {
                show(&main);
                strip.settle();
            }
            Event::UserEvent(Msg::Menu(id)) => match id.as_str() {
                "open" => show(&main),
                "strip" => {
                    let on = edge.is_checked();
                    strip.config.change(&json!({"on": on}));
                    strip.config.save(&strip.data);
                    halo.choose(strip.config.halo, target, &mut context, &proxy, &feed);
                    strip.build(target, &mut context, &proxy, &feed);
                    strip.settle();
                    let now = event("desk", desk(&main, &strip, &halo));
                    let _ = main_view.evaluate_script(&now);
                    strip.say(&now);
                }
                "folder" => {
                    let reply = reply_of(&*engine, "open_folder", json!({"name": ""}));
                    let _ = open_arrived(&reply["data"]["open"]);
                }
                "quit" => {
                    tray.take();
                    crossing.config.on = false;
                    crossing.apply(&engine);
                    engine.shut_down();
                    *flow = ControlFlow::Exit;
                }
                _ => {}
            },
            _ => {}
        }
    })
}

//! Linux desktop capture and input through X11 (works on Xorg and XWayland).
use image::codecs::jpeg::JpegEncoder;
use image::imageops::FilterType;
use image::{ExtendedColorType, RgbImage};
use serde_json::Value;
use std::collections::HashMap;
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::Mutex;
use x11rb::connection::Connection;
use x11rb::protocol::xproto::{ConnectionExt as _, ImageFormat, Window};
use x11rb::protocol::xtest;
use x11rb::rust_connection::RustConnection;

const KEY_PRESS: u8 = 2;
const KEY_RELEASE: u8 = 3;
const BUTTON_PRESS: u8 = 4;
const BUTTON_RELEASE: u8 = 5;
const MOTION_NOTIFY: u8 = 6;

// X11 keysyms for non-printable keys.
const KS_SHIFT_L: u32 = 0xffe1;
const KS_CONTROL_L: u32 = 0xffe3;
const KS_ALT_L: u32 = 0xffe9;
const KS_SUPER_L: u32 = 0xffeb;

struct X11 {
    conn: RustConnection,
    root: Window,
    width: u16,
    height: u16,
    bits_per_pixel: u8,
    keymap: HashMap<u32, (u8, bool)>,
    shift_down: bool,
    auto_shift: bool,
}

impl X11 {
    fn connect() -> Result<Self, String> {
        let (conn, screen_num) = RustConnection::connect(None)
            .map_err(|e| format!("Cannot connect to X11 display: {e}"))?;
        let (root, width, height, bits_per_pixel, min_keycode, max_keycode) = {
            let setup = conn.setup();
            let screen = setup
                .roots
                .get(screen_num)
                .ok_or_else(|| "X11 screen is unavailable.".to_string())?;
            let depth = screen.root_depth;
            let format = setup
                .pixmap_formats
                .iter()
                .find(|format| format.depth == depth)
                .ok_or_else(|| "Unsupported X11 root pixel format.".to_string())?;
            (
                screen.root,
                screen.width_in_pixels,
                screen.height_in_pixels,
                format.bits_per_pixel,
                setup.min_keycode,
                setup.max_keycode,
            )
        };
        let count = max_keycode.saturating_sub(min_keycode).saturating_add(1);
        let mapping = conn
            .get_keyboard_mapping(min_keycode, count)
            .map_err(|e| format!("Could not read the X11 keyboard map: {e}"))?
            .reply()
            .map_err(|e| format!("Could not read the X11 keyboard map: {e}"))?;
        let per = (mapping.keysyms_per_keycode as usize).max(1);
        let mut keymap: HashMap<u32, (u8, bool)> = HashMap::new();
        for index in 0..count as usize {
            let code = min_keycode as usize + index;
            if code > u8::MAX as usize {
                continue;
            }
            for column in 0..per {
                let keysym = mapping
                    .keysyms
                    .get(index * per + column)
                    .copied()
                    .unwrap_or(0);
                if keysym == 0 {
                    continue;
                }
                // Standard X11 layouts put the unshifted symbol in column 0 and
                // the shifted symbol in column 1 (further columns are other groups).
                keymap
                    .entry(keysym)
                    .or_insert((code as u8, column % 2 == 1));
            }
        }
        Ok(Self {
            conn,
            root,
            width,
            height,
            bits_per_pixel,
            keymap,
            shift_down: false,
            auto_shift: false,
        })
    }

    fn fake(&self, type_: u8, detail: u8, root: Window, x: i16, y: i16) -> Result<(), String> {
        xtest::fake_input(&self.conn, type_, detail, 0, root, x, y, 0)
            .map_err(|e| format!("X11 input failed: {e}"))?;
        self.conn
            .flush()
            .map_err(|e| format!("X11 input failed: {e}"))?;
        Ok(())
    }

    fn send_key(&self, type_: u8, code: u8) -> Result<(), String> {
        self.fake(type_, code, 0, 0, 0)
    }

    fn keycode(&self, keysym: u32) -> Option<(u8, bool)> {
        self.keymap.get(&keysym).copied()
    }

    fn key(&mut self, name: &str, pressed: bool) -> Result<(), String> {
        let Some(keysym) = keysym_for(name) else {
            return Ok(());
        };
        let Some((code, shifted)) = self.keycode(keysym) else {
            return Ok(());
        };
        if name.eq_ignore_ascii_case("SHIFT") {
            self.shift_down = pressed;
        }
        let shift_code = self.keycode(KS_SHIFT_L).map(|(code, _)| code);
        if pressed && shifted && !self.shift_down {
            if let Some(shift) = shift_code {
                self.send_key(KEY_PRESS, shift)?;
                self.auto_shift = true;
            }
        }
        self.send_key(if pressed { KEY_PRESS } else { KEY_RELEASE }, code)?;
        if !pressed && self.auto_shift {
            if let Some(shift) = shift_code {
                self.send_key(KEY_RELEASE, shift)?;
            }
            self.auto_shift = false;
        }
        Ok(())
    }

    fn shortcut(&mut self, name: &str) -> Result<(), String> {
        let keysyms: &[u32] = match name {
            "ALT_TAB" => &[KS_ALT_L, 0xff09],
            "SUPER_D" => &[KS_SUPER_L, b'd' as u32],
            "CTRL_L" => &[KS_CONTROL_L, b'l' as u32],
            _ => return Ok(()),
        };
        let mut codes = Vec::new();
        for keysym in keysyms {
            if let Some((code, _)) = self.keycode(*keysym) {
                codes.push(code);
            }
        }
        if codes.len() != keysyms.len() {
            return Ok(());
        }
        for code in &codes {
            self.send_key(KEY_PRESS, *code)?;
        }
        for code in codes.iter().rev() {
            self.send_key(KEY_RELEASE, *code)?;
        }
        Ok(())
    }

    fn button(&self, button: u8, pressed: bool) -> Result<(), String> {
        self.fake(
            if pressed {
                BUTTON_PRESS
            } else {
                BUTTON_RELEASE
            },
            button,
            0,
            0,
            0,
        )
    }
}

fn keysym_for(name: &str) -> Option<u32> {
    let upper = name.to_ascii_uppercase();
    let fixed = match upper.as_str() {
        "CTRL" => KS_CONTROL_L,
        "ALT" => KS_ALT_L,
        "SHIFT" => KS_SHIFT_L,
        "META" => KS_SUPER_L,
        "ENTER" => 0xff0d,
        "TAB" => 0xff09,
        "ESC" => 0xff1b,
        "BACKSPACE" => 0xff08,
        "DELETE" => 0xffff,
        "SPACE" => 0x20,
        "UP" => 0xff52,
        "DOWN" => 0xff54,
        "LEFT" => 0xff51,
        "RIGHT" => 0xff53,
        "HOME" => 0xff50,
        "END" => 0xff57,
        "PAGEUP" => 0xff55,
        "PAGEDOWN" => 0xff56,
        "F1" => 0xffbe,
        "F2" => 0xffbf,
        "F3" => 0xffc0,
        "F4" => 0xffc1,
        "F5" => 0xffc2,
        "F6" => 0xffc3,
        "F7" => 0xffc4,
        "F8" => 0xffc5,
        "F9" => 0xffc6,
        "F10" => 0xffc7,
        "F11" => 0xffc8,
        "F12" => 0xffc9,
        _ => {
            let mut chars = name.chars();
            match (chars.next(), chars.next()) {
                (Some(ch), None) => return Some(ch as u32),
                _ => return None,
            }
        }
    };
    Some(fixed)
}

fn json_int(value: Option<&Value>, default: i64) -> Result<i64, String> {
    match value {
        None | Some(Value::Null) => Ok(default),
        Some(Value::Number(number)) => number
            .as_i64()
            .or_else(|| number.as_f64().map(|f| f as i64))
            .ok_or_else(|| "Expected a number.".to_string()),
        Some(Value::String(text)) => text
            .trim()
            .parse::<i64>()
            .map_err(|_| "Expected a number.".to_string()),
        _ => Err("Expected a number.".to_string()),
    }
}

fn coord(value: Option<&Value>, limit: f64) -> i16 {
    let raw = match value {
        Some(Value::Number(number)) => number.as_f64().unwrap_or(0.0),
        Some(Value::String(text)) => text.trim().parse::<f64>().unwrap_or(0.0),
        _ => 0.0,
    };
    let normalized = if raw.is_nan() {
        0.0
    } else {
        raw.clamp(0.0, 1.0)
    };
    let max = (limit.max(0.0) - 1.0).max(0.0);
    (normalized * max).round().clamp(0.0, i16::MAX as f64) as i16
}

pub struct Desktop {
    max_width: u32,
    jpeg_quality: AtomicU32,
    x11: Mutex<Option<X11>>,
}

impl Desktop {
    pub fn new(max_width: u32, jpeg_quality: u32) -> Self {
        Self {
            max_width,
            jpeg_quality: AtomicU32::new(jpeg_quality),
            x11: Mutex::new(None),
        }
    }

    pub fn set_jpeg_quality(&self, quality: u32) {
        self.jpeg_quality.store(quality, Ordering::Relaxed);
    }

    fn with_x11<T>(&self, action: impl FnOnce(&mut X11) -> Result<T, String>) -> Result<T, String> {
        let mut guard = self
            .x11
            .lock()
            .map_err(|_| "Desktop state is unavailable.".to_string())?;
        if guard.is_none() {
            *guard = Some(X11::connect()?);
        }
        let result = action(guard.as_mut().expect("X11 state was just initialized"));
        if result.is_err() {
            // Drop the connection so a restarted X server or display is picked up.
            *guard = None;
        }
        result
    }

    /// Capture the primary screen and return (JPEG, original width, original height).
    pub fn capture_jpeg(&self) -> Result<(Vec<u8>, u32, u32), String> {
        let (data, width, height, bits_per_pixel) = self.with_x11(|x| {
            let reply = x
                .conn
                .get_image(
                    ImageFormat::Z_PIXMAP,
                    x.root,
                    0,
                    0,
                    x.width,
                    x.height,
                    u32::MAX,
                )
                .map_err(|e| format!("Screen capture failed: {e}"))?
                .reply()
                .map_err(|e| format!("Screen capture failed: {e}"))?;
            Ok((
                reply.data,
                x.width as u32,
                x.height as u32,
                x.bits_per_pixel,
            ))
        })?;

        let pixel_count = width as usize * height as usize;
        let mut rgb = Vec::with_capacity(pixel_count * 3);
        let bytes_per_pixel = (bits_per_pixel as usize).div_ceil(8);
        if bytes_per_pixel < 3 || data.len() < pixel_count * bytes_per_pixel {
            return Err("X11 returned an unsupported or short image buffer.".to_string());
        }
        for pixel in data.chunks_exact(bytes_per_pixel).take(pixel_count) {
            // X11 ZPixmap on little-endian displays is BGRX / BGR.
            rgb.push(pixel[2]);
            rgb.push(pixel[1]);
            rgb.push(pixel[0]);
        }
        let image = RgbImage::from_raw(width, height, rgb)
            .ok_or_else(|| "Could not build the screen image.".to_string())?;
        let (original_width, original_height) = (width, height);
        let image = if width > self.max_width {
            let scaled_height = ((height as f64) * (self.max_width as f64) / (width as f64))
                .round()
                .max(1.0) as u32;
            image::imageops::resize(&image, self.max_width, scaled_height, FilterType::Lanczos3)
        } else {
            image
        };
        let mut output = Vec::new();
        let quality = self.jpeg_quality.load(Ordering::Relaxed).clamp(20, 90) as u8;
        let mut encoder = JpegEncoder::new_with_quality(&mut output, quality);
        encoder
            .encode(
                image.as_raw(),
                image.width(),
                image.height(),
                ExtendedColorType::Rgb8,
            )
            .map_err(|e| format!("JPEG encoding failed: {e}"))?;
        Ok((output, original_width, original_height))
    }

    pub fn pointer(&self, event: &Value, screen_w: f64, screen_h: f64) -> Result<(), String> {
        let kind = event.get("kind").and_then(Value::as_str).unwrap_or("");
        match kind {
            "move" => {
                let x = coord(event.get("x"), screen_w);
                let y = coord(event.get("y"), screen_h);
                self.with_x11(|state| state.fake(MOTION_NOTIFY, 0, state.root, x, y))
            }
            "button" => {
                let button = match event
                    .get("button")
                    .and_then(Value::as_str)
                    .unwrap_or("left")
                {
                    "left" => 1,
                    "right" => 3,
                    "middle" => 2,
                    _ => return Ok(()),
                };
                let pressed = event
                    .get("pressed")
                    .and_then(Value::as_bool)
                    .unwrap_or(true);
                self.with_x11(|state| state.button(button, pressed))
            }
            "scroll" => {
                let dx = json_int(event.get("dx"), 0)?.clamp(-4, 4);
                let dy = json_int(event.get("dy"), 0)?.clamp(-6, 6);
                self.with_x11(|state| {
                    for _ in 0..dx.abs() {
                        let button = if dx > 0 { 7 } else { 6 };
                        state.button(button, true)?;
                        state.button(button, false)?;
                    }
                    for _ in 0..dy.abs() {
                        let button = if dy > 0 { 4 } else { 5 };
                        state.button(button, true)?;
                        state.button(button, false)?;
                    }
                    Ok(())
                })
            }
            _ => Ok(()),
        }
    }

    pub fn key(&self, event: &Value) -> Result<(), String> {
        let Some(value) = event.get("key").and_then(Value::as_str) else {
            return Ok(());
        };
        if value.chars().count() > 40 {
            return Ok(());
        }
        let pressed = event
            .get("pressed")
            .and_then(Value::as_bool)
            .unwrap_or(true);
        self.with_x11(|state| state.key(value, pressed))
    }

    pub fn shortcut(&self, name: &str) -> Result<(), String> {
        self.with_x11(|state| state.shortcut(name))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn key_aliases_map_to_x11_keysyms() {
        assert_eq!(keysym_for("CTRL"), Some(KS_CONTROL_L));
        assert_eq!(keysym_for("ctrl"), Some(KS_CONTROL_L));
        assert_eq!(keysym_for("ENTER"), Some(0xff0d));
        assert_eq!(keysym_for("PAGEUP"), Some(0xff55));
        assert_eq!(keysym_for("F12"), Some(0xffc9));
        assert_eq!(keysym_for("a"), Some(0x61));
        assert_eq!(keysym_for("A"), Some(0x41));
        assert_eq!(keysym_for(""), None);
        assert_eq!(keysym_for("UNKNOWN"), None);
    }

    #[test]
    fn coordinates_are_normalized_and_clamped() {
        assert_eq!(coord(Some(&serde_json::json!(0.5)), 1920.0), 960);
        assert_eq!(coord(Some(&serde_json::json!(1.0)), 1921.0), 1920);
        assert_eq!(coord(Some(&serde_json::json!(-2)), 1920.0), 0);
        assert_eq!(coord(Some(&serde_json::json!("bad")), 1920.0), 0);
    }
}

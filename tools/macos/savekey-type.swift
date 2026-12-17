// SPDX-License-Identifier: AGPL-3.0-or-later
// SaveKey's typing helper on macOS (auto-type), built into SaveKey.app by the Gradle build.
//
// Reads what to type on standard input, one command per line, and posts keyboard events to the app
// in front, as SaveKey (its parent). Characters go as Unicode, so they come out whatever the
// keyboard layout; keys and chords as virtual key codes.
//
// macOS drops such events without a word unless the person has let SaveKey control the Mac
// (Privacy & Security › Accessibility). So the helper checks that first: without it, it asks macOS
// to show its request (which also puts SaveKey in that list, switched off), types nothing and
// prints "noaccess".
//
//   text <base64 of UTF-8>     the characters (a line break is Return, a tab is Tab)
//   key <keycode> [flags]      a key, with modifiers: s shift, c control, a option, m command
//   char <base64> <flags>      a character with modifiers (Ctrl+A and the like), when no key code is known
//   delay <milliseconds>
//
// Prints "ok" at the end. With nothing on standard input, it only checks the permission.
import CoreGraphics
import Foundation

let pause: useconds_t = 12_000
let source = CGEventSource(stateID: .hidSystemState)

func flags(_ s: Substring) -> CGEventFlags {
    var f: CGEventFlags = []
    if s.contains("s") { f.insert(.maskShift) }
    if s.contains("c") { f.insert(.maskControl) }
    if s.contains("a") { f.insert(.maskAlternate) }
    if s.contains("m") { f.insert(.maskCommand) }
    return f
}

/// One key down and up. The flags are set on every event, so modifiers the person still holds
/// (from ⌘⇧V) don't change what is typed.
func press(_ key: CGKeyCode, _ modifiers: CGEventFlags = [], unicode: [UniChar]? = nil) {
    for down in [true, false] {
        guard let event = CGEvent(keyboardEventSource: source, virtualKey: key, keyDown: down) else { continue }
        event.flags = modifiers
        if let u = unicode { event.keyboardSetUnicodeString(stringLength: u.count, unicodeString: u) }
        event.post(tap: .cghidEventTap)
    }
    usleep(pause)
}

func decode(_ s: Substring) -> String {
    String(decoding: Data(base64Encoded: String(s)) ?? Data(), as: UTF8.self)
}

if !CGPreflightPostEventAccess() {
    _ = CGRequestPostEventAccess()
    print("noaccess")
    exit(3)
}

while let line = readLine(strippingNewline: true) {
    let parts = line.split(separator: " ", omittingEmptySubsequences: false)
    guard parts.count >= 2 else { continue }
    switch parts[0] {
    case "text":
        for ch in decode(parts[1]) {
            switch ch {
            case "\n", "\r\n": press(36)
            case "\t": press(48)
            case "\r": continue
            default: press(0, unicode: Array(String(ch).utf16))
            }
        }
    case "key":
        if let code = CGKeyCode(parts[1]) { press(code, parts.count > 2 ? flags(parts[2]) : []) }
    case "char":
        press(0, parts.count > 2 ? flags(parts[2]) : [], unicode: Array(decode(parts[1]).utf16))
    case "delay":
        if let ms = UInt32(parts[1]) { usleep(min(ms, 10_000) * 1000) }
    default:
        break
    }
}
print("ok")

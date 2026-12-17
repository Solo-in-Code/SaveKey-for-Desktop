// SPDX-License-Identifier: AGPL-3.0-or-later
// SaveKey's typing helper on macOS (auto-type), built into SaveKey.app by the Gradle build.
//
// Reads what to type on standard input, one command per line, and posts keyboard events to the app
// being filled into, as SaveKey (its parent, which macOS holds responsible for it). Characters go as
// Unicode, so they come out whatever the keyboard layout; keys and chords as virtual key codes.
//
//   away <pid>                 SaveKey (that process) steps aside: it is hidden, as ⌘H does, so the
//                              app used before it comes back to the front. That app is typed into.
//   text <base64 of UTF-8>     the characters (a line break is Return, a tab is Tab)
//   key <keycode> [flags]      a key, with modifiers: s shift, c control, a option, m command
//   char <base64> <flags>      a character with modifiers (Ctrl+A and the like), when no key code is known
//   delay <milliseconds>
//
// Answers on one line:
//   ok
//   noaccess           macOS doesn't let SaveKey type at all; it was asked to show its request
//   noaccess <app>     macOS 27.3 and later: SaveKey may not control that app
//   stopped            the app being filled into didn't come to the front, or didn't stay there:
//                      nothing more was typed (SaveKey never types into another app)
// With nothing on standard input, it only checks the permission, and asks for it.
//
// The permission: before macOS 27.3, Accessibility (posting keyboard events anywhere). From 27.3,
// System & App Protection Override, given either for the whole Mac or for chosen apps, each "Ask
// First" or "At Any Time". Without the whole Mac, the keys go to the chosen app only (to its process).
import AppKit
import ApplicationServices
import CoreGraphics
import Foundation

let version = ProcessInfo.processInfo.operatingSystemVersion
/// macOS 27.3 and later: SaveKey can be allowed to control chosen apps only.
let chosenApps = version.majorVersion > 27 || (version.majorVersion == 27 && version.minorVersion >= 3)
let prompt = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
/// macOS 27.3's option for asking about one app (kAXTrustedCheckOptionTargetBundleIdentifier); older macOS ignores it.
let targetApp = "AXTrustedCheckOptionTargetBundleIdentifier"
let source = CGEventSource(stateID: .hidSystemState)

/// SaveKey, once hidden; the app typed into; whether the keys go to that app's process only.
var saveKey: NSRunningApplication?
var target: NSRunningApplication?
var toTargetOnly = false

/// Lets this process see what changes on screen (which app is in front) while it waits.
func wait(_ seconds: Double) {
    RunLoop.main.run(until: Date(timeIntervalSinceNow: seconds))
}

func front() -> NSRunningApplication? {
    NSWorkspace.shared.frontmostApplication
}

func isInFront(_ app: NSRunningApplication) -> Bool {
    front()?.processIdentifier == app.processIdentifier
}

func answer(_ s: String) -> Never {
    print(s)
    exit(s == "ok" ? 0 : 3)
}

/// A refusal: SaveKey comes back, so its message is seen.
func fail(_ s: String) -> Never {
    if let app = saveKey {
        _ = app.unhide()
        _ = app.activate(options: [.activateAllWindows])
    }
    answer(s)
}

/// Whether macOS lets SaveKey type at all: before 27.3, Accessibility; from 27.3, control of at least one app.
func allowedAtAll(ask: Bool) -> Bool {
    if CGPreflightPostEventAccess() { return true }
    if chosenApps {
        if AXIsProcessTrusted() { return true }
        if ask { _ = AXIsProcessTrustedWithOptions([prompt: true] as CFDictionary) }
        return false
    }
    if ask { _ = CGRequestPostEventAccess() }
    return false
}

/// macOS 27.3 and later, without control of the whole Mac: whether SaveKey may control this app now.
/// With ask, macOS may ask the person ("Ask First").
func allowed(_ app: NSRunningApplication, ask: Bool) -> Bool {
    guard toTargetOnly, let id = app.bundleIdentifier else { return true }
    var options: [String: Any] = [targetApp: id]
    if ask { options[prompt] = true }
    return AXIsProcessTrustedWithOptions(options as CFDictionary)
}

/// Waits until the app is in front again (after a question from macOS), up to 2 seconds.
func backInFront(_ app: NSRunningApplication) -> Bool {
    let end = Date(timeIntervalSinceNow: 2)
    while Date() < end {
        if isInFront(app) {
            wait(0.15)
            return true
        }
        wait(0.02)
    }
    return false
}

/// Whether SaveKey may control the app, waiting up to a minute while macOS asks the person
/// ("Allow SaveKey to temporarily control Safari?").
func permission(for app: NSRunningApplication) -> Bool {
    if allowed(app, ask: true) { return true }
    let end = Date(timeIntervalSinceNow: 60)
    var inFrontSince = Date()
    while Date() < end {
        wait(0.2)
        if allowed(app, ask: false) {
            if !isInFront(app) { _ = app.activate(options: []) }
            return backInFront(app)
        }
        if isInFront(app) {
            // No question on screen, or it was answered with Not Now.
            if Date().timeIntervalSince(inFrontSince) > 1.5 { return false }
        } else {
            inFrontSince = Date()
        }
    }
    return false
}

/// SaveKey steps aside, as ⌘H does: macOS brings back the app used before it. Returns that app.
func stepAside(_ pid: pid_t) -> NSRunningApplication? {
    wait(0.01)
    if let app = front(), app.processIdentifier != pid { return app }
    saveKey = NSRunningApplication(processIdentifier: pid)
    _ = saveKey?.hide()
    let end = Date(timeIntervalSinceNow: 2)
    while Date() < end {
        wait(0.02)
        if let app = front(), app.processIdentifier != pid {
            wait(0.15) // the app puts the keyboard back in its field
            return app
        }
    }
    return nil
}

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
    // Never into another app: stop when the app being filled into is no longer in front.
    if let app = target, !isInFront(app) { fail("stopped") }
    for down in [true, false] {
        guard let event = CGEvent(keyboardEventSource: source, virtualKey: key, keyDown: down) else { continue }
        event.flags = modifiers
        if let u = unicode { event.keyboardSetUnicodeString(stringLength: u.count, unicodeString: u) }
        if toTargetOnly, let app = target {
            event.postToPid(app.processIdentifier)
        } else {
            event.post(tap: .cghidEventTap)
        }
    }
    wait(0.012)
}

func decode(_ s: Substring) -> String {
    String(decoding: Data(base64Encoded: String(s)) ?? Data(), as: UTF8.self)
}

var lines: [String] = []
while let line = readLine(strippingNewline: true) { lines.append(line) }

if !allowedAtAll(ask: lines.isEmpty) { answer("noaccess") }

for line in lines {
    let parts = line.split(separator: " ", omittingEmptySubsequences: false)
    guard parts.count >= 2 else { continue }
    switch parts[0] {
    case "away":
        guard let pid = pid_t(parts[1]) else { continue }
        guard let app = stepAside(pid) else { fail("stopped") }
        target = app
        toTargetOnly = chosenApps && !CGPreflightPostEventAccess()
        if !permission(for: app) { fail("noaccess " + (app.localizedName ?? app.bundleIdentifier ?? "")) }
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
        if let ms = UInt32(parts[1]) { wait(Double(min(ms, 10_000)) / 1000) }
    default:
        break
    }
}
answer("ok")

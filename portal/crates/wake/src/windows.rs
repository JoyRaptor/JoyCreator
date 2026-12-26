//! What Windows knows about the adapters. Every call here only reads.
#![allow(unsafe_code)]

use std::io;
use std::net::Ipv4Addr;
use std::os::windows::process::CommandExt;
use std::process::Command;
use std::ptr::{null, null_mut};

use windows_sys::Win32::Foundation::{ERROR_BUFFER_OVERFLOW, ERROR_NO_DATA, NO_ERROR};
use windows_sys::Win32::NetworkManagement::IpHelper::{
    GAA_FLAG_SKIP_ANYCAST, GAA_FLAG_SKIP_DNS_SERVER, GAA_FLAG_SKIP_MULTICAST, GetAdaptersAddresses,
    GetIfEntry2, IF_TYPE_ETHERNET_CSMACD, IF_TYPE_IEEE80211, IP_ADAPTER_ADDRESSES_LH, MIB_IF_ROW2,
};
use windows_sys::Win32::NetworkManagement::Ndis::{IfOperStatusUp, NdisPhysicalMediumBluetooth};
use windows_sys::Win32::Networking::WinSock::{AF_INET, AF_UNSPEC, SOCKADDR_IN};
use windows_sys::Win32::System::Registry::{HKEY_LOCAL_MACHINE, RRF_RT_REG_SZ, RegGetValueW};

use crate::{Adapter, Kind, MacAddress};

pub(crate) fn adapters() -> io::Result<Vec<Adapter>> {
    let flags = GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_DNS_SERVER;
    let mut size: u32 = 16 * 1024;
    let mut buffer: Vec<u64>;
    let mut tries = 0;
    loop {
        // u64 so that the structures inside are properly aligned.
        buffer = vec![0; (size as usize).div_ceil(8)];
        // SAFETY: the buffer is at least `size` bytes long and aligned.
        let result = unsafe {
            GetAdaptersAddresses(
                u32::from(AF_UNSPEC),
                flags,
                null(),
                buffer.as_mut_ptr().cast(),
                &mut size,
            )
        };
        tries += 1;
        match result {
            NO_ERROR => break,
            ERROR_NO_DATA => return Ok(Vec::new()),
            ERROR_BUFFER_OVERFLOW if tries < 4 => {}
            code => return Err(io::Error::from_raw_os_error(code as i32)),
        }
    }
    let mut out = Vec::new();
    let mut next = buffer.as_ptr().cast::<IP_ADAPTER_ADDRESSES_LH>();
    while !next.is_null() {
        // SAFETY: Windows filled the list inside `buffer`, which outlives the loop.
        let a = unsafe { &*next };
        next = a.Next;
        let kind = match a.IfType {
            IF_TYPE_ETHERNET_CSMACD => Kind::Wired,
            IF_TYPE_IEEE80211 => Kind::Wireless,
            _ => continue,
        };
        if a.PhysicalAddressLength != 6 || !is_real(a) {
            continue;
        }
        let mut mac = [0; 6];
        mac.copy_from_slice(&a.PhysicalAddress[..6]);
        let mut ipv4 = Vec::new();
        let mut address = a.FirstUnicastAddress;
        while !address.is_null() {
            // SAFETY: part of the same list in `buffer`.
            let u = unsafe { &*address };
            address = u.Next;
            let raw = u.Address.lpSockaddr;
            // SAFETY: a non-null socket address has at least its family field,
            // and an AF_INET one is a SOCKADDR_IN.
            if !raw.is_null() && unsafe { (*raw).sa_family } == AF_INET {
                let ip = unsafe { (*raw.cast::<SOCKADDR_IN>()).sin_addr.S_un.S_addr };
                ipv4.push((Ipv4Addr::from(ip.to_ne_bytes()), u.OnLinkPrefixLength));
            }
        }
        // SAFETY: these are NUL-terminated strings owned by `buffer`.
        out.push(unsafe {
            Adapter {
                name: wide(a.FriendlyName),
                device: wide(a.Description),
                kind,
                mac: MacAddress(mac),
                up: a.OperStatus == IfOperStatusUp,
                ipv4,
                id: narrow(a.AdapterName),
            }
        });
    }
    Ok(out)
}

/// A piece of hardware, not a virtual switch, a VPN or Bluetooth.
fn is_real(a: &IP_ADAPTER_ADDRESSES_LH) -> bool {
    // SAFETY: an all-zero MIB_IF_ROW2 is a valid value; only the id is set.
    let mut row: MIB_IF_ROW2 = unsafe { std::mem::zeroed() };
    row.InterfaceLuid = a.Luid;
    // SAFETY: `row` is a whole structure that Windows may write into.
    let found = unsafe { GetIfEntry2(&mut row) } == NO_ERROR;
    // The lowest bit is "HardwareInterface".
    found
        && row.InterfaceAndOperStatusFlags._bitfield & 1 != 0
        && row.PhysicalMediumType != NdisPhysicalMediumBluetooth
}

/// # Safety
/// `p` is null or points to a NUL-terminated UTF-16 string.
unsafe fn wide(p: *const u16) -> String {
    if p.is_null() {
        return String::new();
    }
    let mut len = 0;
    while unsafe { *p.add(len) } != 0 {
        len += 1;
    }
    String::from_utf16_lossy(unsafe { std::slice::from_raw_parts(p, len) })
}

/// # Safety
/// `p` is null or points to a NUL-terminated byte string.
unsafe fn narrow(p: *const u8) -> String {
    if p.is_null() {
        return String::new();
    }
    unsafe { std::ffi::CStr::from_ptr(p.cast()) }
        .to_string_lossy()
        .into_owned()
}

/// What `powercfg` lists as allowed to wake the PC. Needs no administrator.
pub(crate) fn armed_devices() -> io::Result<String> {
    let root = std::env::var_os("SystemRoot").ok_or(io::ErrorKind::NotFound)?;
    // The full path, so that no other program of that name can be run.
    let out = Command::new(std::path::Path::new(&root).join("System32\\powercfg.exe"))
        .args(["/devicequery", "wake_armed"])
        .creation_flags(0x0800_0000) // no console window
        .output()?;
    if !out.status.success() {
        return Err(io::Error::other("powercfg failed"));
    }
    Ok(String::from_utf8_lossy(&out.stdout).into_owned())
}

/// The adapter driver's "wake on magic packet" setting, if it has one.
pub(crate) fn magic_packet_setting(id: &str) -> Option<bool> {
    const CLASS: &str =
        r"SYSTEM\CurrentControlSet\Control\Class\{4d36e972-e325-11ce-bfc1-08002be10318}";
    for n in 0..200 {
        let key = format!(r"{CLASS}\{n:04}");
        let Some(this) = registry_text(&key, "NetCfgInstanceId") else {
            continue;
        };
        if this.eq_ignore_ascii_case(id) {
            return match registry_text(&key, "*WakeOnMagicPacket")?.as_str() {
                "1" => Some(true),
                "0" => Some(false),
                _ => None,
            };
        }
    }
    None
}

fn registry_text(key: &str, value: &str) -> Option<String> {
    let z = |s: &str| s.encode_utf16().chain([0]).collect::<Vec<u16>>();
    let mut buffer = [0u16; 128];
    let mut bytes = size_of_val(&buffer) as u32;
    // SAFETY: the strings end in NUL and `bytes` is the size of `buffer`.
    let result = unsafe {
        RegGetValueW(
            HKEY_LOCAL_MACHINE,
            z(key).as_ptr(),
            z(value).as_ptr(),
            RRF_RT_REG_SZ,
            null_mut(),
            buffer.as_mut_ptr().cast(),
            &mut bytes,
        )
    };
    (result == NO_ERROR).then(|| {
        let text = String::from_utf16_lossy(&buffer[..bytes as usize / 2]);
        text.trim_end_matches('\0').to_owned()
    })
}

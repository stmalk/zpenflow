//! Local adapter addresses for the tablet's manual Wi-Fi connection screen.

use std::net::Ipv4Addr;

#[derive(Debug, serde::Serialize)]
pub struct LocalAddress {
    pub adapter: String,
    pub address: String,
}

fn usable(address: Ipv4Addr) -> bool {
    !address.is_loopback()
        && !address.is_link_local()
        && !address.is_unspecified()
        && !address.is_multicast()
        && !address.is_broadcast()
}

#[tauri::command]
pub fn get_local_addresses() -> Result<Vec<LocalAddress>, String> {
    use windows::Win32::Foundation::{ERROR_BUFFER_OVERFLOW, ERROR_NO_DATA};
    use windows::Win32::NetworkManagement::IpHelper::{
        GetAdaptersAddresses, GAA_FLAG_SKIP_ANYCAST, GAA_FLAG_SKIP_DNS_SERVER,
        GAA_FLAG_SKIP_MULTICAST, IP_ADAPTER_ADDRESSES_LH,
    };
    use windows::Win32::NetworkManagement::Ndis::IfOperStatusUp;
    use windows::Win32::Networking::WinSock::{AF_INET, SOCKADDR_IN};

    let mut size = 15_000u32;
    for _ in 0..3 {
        // usize storage provides the native pointer alignment required by the
        // adapter records. All linked pointers remain owned by this buffer.
        let mut storage = vec![0usize; (size as usize).div_ceil(std::mem::size_of::<usize>())];
        let first = storage.as_mut_ptr().cast::<IP_ADAPTER_ADDRESSES_LH>();
        let status = unsafe {
            GetAdaptersAddresses(
                AF_INET.0 as u32,
                GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_DNS_SERVER,
                None,
                Some(first),
                &mut size,
            )
        };
        if status == ERROR_BUFFER_OVERFLOW.0 {
            continue;
        }
        if status == ERROR_NO_DATA.0 {
            return Ok(Vec::new());
        }
        if status != 0 {
            return Err(format!(
                "Could not list network addresses (Windows error {status})"
            ));
        }
        let mut addresses = Vec::new();
        let mut current = first;
        // Windows populated the pointer-linked records in storage above.
        unsafe {
            while let Some(adapter) = current.as_ref() {
                if adapter.OperStatus == IfOperStatusUp {
                    let name = if adapter.FriendlyName.is_null() {
                        "Network adapter".into()
                    } else {
                        adapter
                            .FriendlyName
                            .to_string()
                            .unwrap_or_else(|_| "Network adapter".into())
                    };
                    let mut current_address = adapter.FirstUnicastAddress;
                    while let Some(unicast) = current_address.as_ref() {
                        let socket = unicast.Address.lpSockaddr;
                        if !socket.is_null()
                            && unicast.Address.iSockaddrLength as usize
                                >= std::mem::size_of::<SOCKADDR_IN>()
                            && (*socket).sa_family == AF_INET
                        {
                            let ipv4 = &*socket.cast::<SOCKADDR_IN>();
                            let address = Ipv4Addr::from(ipv4.sin_addr.S_un.S_addr.to_ne_bytes());
                            if usable(address) {
                                addresses.push(LocalAddress {
                                    adapter: name.clone(),
                                    address: address.to_string(),
                                });
                            }
                        }
                        current_address = unicast.Next;
                    }
                }
                current = adapter.Next;
            }
        }
        addresses.sort_by_key(|item| {
            let private = item
                .address
                .parse::<Ipv4Addr>()
                .is_ok_and(|ip| ip.is_private());
            (!private, item.adapter.clone(), item.address.clone())
        });
        addresses.dedup_by(|a, b| a.adapter == b.adapter && a.address == b.address);
        return Ok(addresses);
    }
    Err("Network adapters changed while reading addresses. Click Refresh addresses.".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn excludes_addresses_that_cannot_reach_the_pc_from_the_tablet() {
        for address in [
            "127.0.0.1",
            "169.254.1.2",
            "0.0.0.0",
            "224.0.0.1",
            "255.255.255.255",
        ] {
            assert!(!usable(address.parse().unwrap()), "{address}");
        }
        for address in ["192.168.50.10", "10.0.0.5", "172.16.1.8"] {
            assert!(usable(address.parse().unwrap()), "{address}");
        }
    }

    #[test]
    fn enumerates_real_adapters_without_shell_or_network_requests() {
        for item in get_local_addresses().expect("Windows adapter enumeration") {
            assert!(usable(item.address.parse().unwrap()));
            assert!(!item.adapter.is_empty());
            println!("{}: {}", item.adapter, item.address);
        }
    }
}

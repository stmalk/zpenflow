//! Direct TCP transport for a trusted local Wi-Fi network.
//!
//! A length-prefixed pairing password is checked before exposing a stream to
//! the session. Traffic is unencrypted; do not expose this port to the Internet.

use crate::{Transport, TransportStream};
use async_trait::async_trait;
use std::{io, net::SocketAddr, time::Duration};
use tokio::{io::AsyncReadExt, net::TcpListener, sync::Mutex};

/// Authenticated local-network listener, independent of ADB.
pub struct WifiTransport {
    listener: Mutex<Option<TcpListener>>,
    password: Vec<u8>,
    addr: SocketAddr,
}

impl WifiTransport {
    /// Bind to the selected interface and port. Passwords are 12–128 UTF-8 bytes.
    pub async fn bind(addr: &str, password: &str) -> io::Result<Self> {
        if !(12..=128).contains(&password.len()) {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "Wi-Fi password must be 12–128 bytes",
            ));
        }
        let listener = TcpListener::bind(addr).await?;
        let addr = listener.local_addr()?;
        Ok(Self {
            listener: Mutex::new(Some(listener)),
            password: password.as_bytes().to_vec(),
            addr,
        })
    }

    /// Actual listening address, including an OS-assigned port when using port zero.
    pub fn local_addr(&self) -> SocketAddr {
        self.addr
    }
}

#[async_trait]
impl Transport for WifiTransport {
    async fn accept(&self) -> io::Result<TransportStream> {
        let guard = self.listener.lock().await;
        let listener = guard
            .as_ref()
            .ok_or_else(|| io::Error::new(io::ErrorKind::NotConnected, "transport shut down"))?;
        loop {
            let (mut socket, peer) = listener.accept().await?;
            socket.set_nodelay(true)?;
            let authenticated = tokio::time::timeout(Duration::from_secs(5), async {
                let len = socket.read_u16().await? as usize;
                if len != self.password.len() {
                    return Ok::<bool, io::Error>(false);
                }
                let mut supplied = vec![0; len];
                socket.read_exact(&mut supplied).await?;
                // Compare every byte, without stopping at the first mismatch.
                Ok(supplied
                    .iter()
                    .zip(&self.password)
                    .fold(0u8, |diff, (a, b)| diff | (a ^ b))
                    == 0)
            })
            .await;
            if !matches!(authenticated, Ok(Ok(true))) {
                continue;
            }
            let (reader, writer) = socket.into_split();
            return Ok(TransportStream {
                reader: Box::new(reader),
                writer: Box::new(writer),
                peer_label: format!("wifi:{peer}"),
            });
        }
    }

    async fn shutdown(&self) -> io::Result<()> {
        // Callers must cancel an outstanding accept before shutting down.
        *self.listener.lock().await = None;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::{
        io::{AsyncReadExt, AsyncWriteExt},
        net::TcpStream,
    };

    #[tokio::test]
    async fn rejects_wrong_password_then_preserves_session_bytes() {
        let transport = WifiTransport::bind("127.0.0.1:0", "test-password-123")
            .await
            .unwrap();
        let addr = transport.local_addr();
        let client = tokio::spawn(async move {
            let mut bad = TcpStream::connect(addr).await.unwrap();
            bad.write_u16(3).await.unwrap();
            assert_eq!(bad.read(&mut [0]).await.unwrap(), 0);
            let mut wrong = TcpStream::connect(addr).await.unwrap();
            wrong.write_u16(17).await.unwrap();
            wrong.write_all(b"wrong-password123").await.unwrap();
            assert_eq!(wrong.read(&mut [0]).await.unwrap(), 0);
            let mut good = TcpStream::connect(addr).await.unwrap();
            good.write_u16(17).await.unwrap();
            good.write_all(b"test-password-123hello").await.unwrap();
            let mut response = [0; 2];
            good.read_exact(&mut response).await.unwrap();
            assert_eq!(&response, b"ok");
        });
        let mut stream = tokio::time::timeout(Duration::from_secs(3), transport.accept())
            .await
            .unwrap()
            .unwrap();
        let mut bytes = [0; 5];
        stream.reader.read_exact(&mut bytes).await.unwrap();
        assert_eq!(&bytes, b"hello");
        stream.writer.write_all(b"ok").await.unwrap();
        client.await.unwrap();
        transport.shutdown().await.unwrap();
        assert!(transport.accept().await.is_err());
    }
}

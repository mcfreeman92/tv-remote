package io.github.mcfreeman92.tvremote.protocol

import java.security.PrivateKey
import java.security.cert.X509Certificate

/** What identifies this phone to the TV: a key pair and its self-signed certificate. */
class ClientIdentity(val privateKey: PrivateKey, val certificate: X509Certificate)

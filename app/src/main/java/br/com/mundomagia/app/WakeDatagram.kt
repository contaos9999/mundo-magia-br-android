package br.com.mundomagia.app

import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel

internal object WakeDatagram {
    fun send(channel:DatagramChannel,packet:ByteArray,target:InetSocketAddress,dispatch:((()->Boolean)->Boolean)):Boolean {
        require(!channel.isBlocking)
        return dispatch{channel.send(ByteBuffer.wrap(packet),target)==packet.size}
    }
}

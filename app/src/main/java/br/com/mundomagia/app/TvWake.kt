package br.com.mundomagia.app
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import br.com.mundomagia.domain.HomeEndpoint
import br.com.mundomagia.domain.WakePacket
import java.net.*
import java.nio.channels.DatagramChannel

/** One local Wi-Fi broadcast, no discovery, remote forwarding, repeated packets or assumed success. */
object TvWake {
    fun send(context:Context,ip:String,mac:String,pinVerified:Boolean,consent:Boolean,active:()->Boolean,
        dispatch:((()->Boolean)->Boolean)):Boolean=try{
        require(pinVerified&&consent&&active())
        val ep=HomeEndpoint.parse("https://"+ip,"light.probe")?:error("target")
        require(ep.base=="https://"+ip)
        val packet=WakePacket.build(mac)?:error("mac")
        val manager=context.getSystemService(ConnectivityManager::class.java)?:error("connectivity")
        val network=manager.activeNetwork?:error("network")
        val caps=manager.getNetworkCapabilities(network)?:error("caps")
        require(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
        val links=manager.getLinkProperties(network)?:error("links")
        val target=InetAddress.getByName(ip).address
        val candidates=links.linkAddresses.mapNotNull{la->WakePacket.broadcast(la.address.address,target,la.prefixLength)?.let{la.address to it}}
        val (local,broadcast)=candidates.single()
        DatagramChannel.open(StandardProtocolFamily.INET).use{channel->
            val s=channel.socket()
            s.broadcast=true;s.bind(InetSocketAddress(local,0));network.bindSocket(s)
            channel.configureBlocking(false)
            require(active())
            WakeDatagram.send(channel,packet,InetSocketAddress(InetAddress.getByAddress(broadcast),9)){send->
                dispatch{active()&&send()}
            }
        }
    }catch(_:Exception){false}
}

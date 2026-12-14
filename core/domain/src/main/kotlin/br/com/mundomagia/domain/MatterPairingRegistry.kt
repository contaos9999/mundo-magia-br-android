package br.com.mundomagia.domain

/** Local bookkeeping. A pending record never grants an operational device identity. */
object MatterPairingRegistry {
    data class Node(val id:Long,val vendor:Int,val product:Int){
        init{require(id>0&&vendor in 1..0xFFEF&&product in 1..65535)}
    }
    const val PENDING="mmb/pending-pair"
    const val NODES="mmb/paired-nodes"
    const val REMOVAL="mmb/pending-removal"
    const val LIMIT=32
    fun encode(node:Node)="${node.id}|${node.vendor}|${node.product}"
    fun decode(value:String):Node{
        require(value.length in 5..32)
        val p=value.split('|');require(p.size==3)
        return Node(p[0].toLong(),p[1].toInt(),p[2].toInt()).also{require(encode(it)==value)}
    }
    fun nodes(raw:String?):List<Node>{
        if(raw==null||raw=="")return emptyList()
        require(raw.length<=LIMIT*33)
        return raw.split('\n').map(::decode).also{require(it.size<=LIMIT&&it.map(Node::id).distinct().size==it.size)}
    }
    fun begin(node:Node,raw:String?,pending:String?):String{
        require(pending==null)
        val existing=nodes(raw)
        require(existing.size<LIMIT&&existing.none{it.id==node.id})
        return encode(node)
    }
    fun confirm(node:Node,raw:String?,pending:String?):String{
        require(pending!=null&&decode(pending)==node)
        val existing=nodes(raw)
        require(existing.size<LIMIT&&existing.none{it.id==node.id})
        return (existing+node).joinToString("\n",transform=::encode)
    }
    fun removalTarget(id:Long,raw:String?,pending:String?,removal:String?):Node{
        require(id>0)
        val known=nodes(raw).firstOrNull{it.id==id}
        val incomplete=pending?.let(::decode)
        val target=known?:incomplete?.takeIf{it.id==id}?:error("Unknown node")
        require(removal==null||decode(removal)==target)
        require(incomplete==null||incomplete==target)
        return target
    }
    fun remainingAfterRemoval(target:Node,raw:String?,pending:String?,removal:String?):String{
        require(removal!=null&&removalTarget(target.id,raw,pending,removal)==target)
        return nodes(raw).filterNot{it.id==target.id}.joinToString("\n",transform=::encode)
    }
}

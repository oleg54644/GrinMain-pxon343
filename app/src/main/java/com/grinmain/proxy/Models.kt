package com.grinmain.proxy

data class Cred(val user: String, val pass: String)

data class Server(
    val id: Int,
    val name: String,
    val host: String,
    val port: Int,
    val creds: List<Cred>,
    var pingMs: Long = -1L
)

object Servers {
    val list = mutableListOf(
        Server(
            id = 1,
            name = "Германия 1 Http",
            host = "2.26.51.248",
            port = 28107,
            creds = listOf(
                Cred("vm6iclml", "g9jnpjcgyr23"),
                Cred("0rlq2i6v", "r2p6uu9i2qku"),
                Cred("3kh836va", "w8yxwl6g7skx"),
                Cred("ld6rao4s", "msfsfhbp3iv2"),
                Cred("98orl6us", "xwjjaqge2mb4"),
                Cred("m9sal9vx", "mozefojzucp4"),
                Cred("pv1wvmuc", "in7vl3mxist8"),
                Cred("dficpo7w", "84ghfhfuz8za")
            )
        ),
        Server(
            id = 2,
            name = "Германия 2 Http",
            host = "2.26.51.248",
            port = 53048,
            creds = listOf(
                Cred("s8ep6uqr", "jx3ijjdptzoi"),
                Cred("kz85w91o", "662y68i70mu3"),
                Cred("geifvrxp", "m2z3uv199w6v"),
                Cred("ad30x1sy", "nrps2i83cge3"),
                Cred("m6eiv1d0", "q8wzw7rl0j0a"),
                Cred("pgfo0pgb", "ld7ukam09aob"),
                Cred("ynnaglk3", "28fo5knwunyb")
            )
        )
    )
}

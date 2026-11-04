package net.averkhoglyad.comersant.core.data


data class State(val accounts: Accounts = Accounts(),
                 val profit: Long = 0L,
                 val estateTaxAmount: Long = 0,
                 val landTaxAmount: Long = 0)
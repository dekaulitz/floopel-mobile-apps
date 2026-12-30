package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.domain.model.NationalityOption

/** Index only server choices. The reference table supplies search keys, never extra nationalities. */
internal class NationalitySearch(options: List<NationalityOption>) {
    private class Entry(val option: NationalityOption) {
        val label = option.label.countryKey()
        val names = listOf(label, option.alternateLabel.countryKey()) + aliases[option.code].orEmpty()

        fun rank(query: String, code: String): Int? = when {
            option.code == code || alpha3[option.code] == code -> 0
            query in names -> 1
            names.any { it.startsWith(query) } -> 2
            names.any { query in it } -> 3
            else -> null
        }
    }

    private val entries = options.distinctBy { it.code }.map(::Entry).sortedBy { it.label }

    fun matches(input: String, selected: String, phoneRegion: Boolean = false): List<NationalityOption> {
        if (input.isBlank()) return entries.sortedByDescending { it.option.code == selected }.map { it.option }
        if (phoneRegion) {
            val digits = input.trim().removePrefix("+")
            if (digits.isNotEmpty() && digits.all { it in '0'..'9' }) {
                return entries.map { it.option }.filter { it.callingCode?.startsWith("+$digits") == true }
            }
        }
        val query = input.countryKey()
        if (query.isEmpty()) return emptyList()
        val code = query.uppercase()
        val groups = List(4) { mutableListOf<NationalityOption>() }
        for (entry in entries) entry.rank(query, code)?.let { groups[it].add(entry.option) }
        return groups.flatten()
    }
}

// Latin spellings in the Indonesian and English labels, including composed and decomposed accents.
private fun String.countryKey(): String = buildString {
    for (c in this@countryKey.lowercase()) {
        when (c) {
            in "àáâãäåāăą" -> append('a')
            in "çćč" -> append('c')
            in "èéêëēěę" -> append('e')
            in "ìíîïī" -> append('i')
            in "ñń" -> append('n')
            in "òóôõöøō" -> append('o')
            in "šş" -> append('s')
            in "ùúûüū" -> append('u')
            in "ýÿ" -> append('y')
            in "žźż" -> append('z')
            else -> when {
                c.isLetterOrDigit() -> append(c)
                c.category == CharCategory.NON_SPACING_MARK -> Unit
                isNotEmpty() && last() != ' ' -> append(' ')
            }
        }
    }
}.trimEnd()

private val aliases = mapOf(
    "GB" to listOf("uk", "britania raya"), "US" to listOf("as", "amerika"),
    "AE" to listOf("uae", "uea"), "CN" to listOf("cina", "rrc"),
    "KR" to listOf("korsel"), "KP" to listOf("korut"), "CI" to listOf("pantai gading"),
    "TR" to listOf("turkey"), "NL" to listOf("holland"),
)

// ISO 3166-1 alpha-3 search equivalents from TravelerRelayout/country-codes.json.
private val alpha3 = mapOf(
    "AD" to "AND", "AE" to "ARE", "AF" to "AFG", "AG" to "ATG", "AI" to "AIA", "AL" to "ALB",
    "AM" to "ARM", "AO" to "AGO", "AQ" to "ATA", "AR" to "ARG", "AS" to "ASM", "AT" to "AUT",
    "AU" to "AUS", "AW" to "ABW", "AX" to "ALA", "AZ" to "AZE", "BA" to "BIH", "BB" to "BRB",
    "BD" to "BGD", "BE" to "BEL", "BF" to "BFA", "BG" to "BGR", "BH" to "BHR", "BI" to "BDI",
    "BJ" to "BEN", "BL" to "BLM", "BM" to "BMU", "BN" to "BRN", "BO" to "BOL", "BQ" to "BES",
    "BR" to "BRA", "BS" to "BHS", "BT" to "BTN", "BV" to "BVT", "BW" to "BWA", "BY" to "BLR",
    "BZ" to "BLZ", "CA" to "CAN", "CC" to "CCK", "CD" to "COD", "CF" to "CAF", "CG" to "COG",
    "CH" to "CHE", "CI" to "CIV", "CK" to "COK", "CL" to "CHL", "CM" to "CMR", "CN" to "CHN",
    "CO" to "COL", "CR" to "CRI", "CU" to "CUB", "CV" to "CPV", "CW" to "CUW", "CX" to "CXR",
    "CY" to "CYP", "CZ" to "CZE", "DE" to "DEU", "DJ" to "DJI", "DK" to "DNK", "DM" to "DMA",
    "DO" to "DOM", "DZ" to "DZA", "EC" to "ECU", "EE" to "EST", "EG" to "EGY", "EH" to "ESH",
    "ER" to "ERI", "ES" to "ESP", "ET" to "ETH", "FI" to "FIN", "FJ" to "FJI", "FK" to "FLK",
    "FM" to "FSM", "FO" to "FRO", "FR" to "FRA", "GA" to "GAB", "GB" to "GBR", "GD" to "GRD",
    "GE" to "GEO", "GF" to "GUF", "GG" to "GGY", "GH" to "GHA", "GI" to "GIB", "GL" to "GRL",
    "GM" to "GMB", "GN" to "GIN", "GP" to "GLP", "GQ" to "GNQ", "GR" to "GRC", "GS" to "SGS",
    "GT" to "GTM", "GU" to "GUM", "GW" to "GNB", "GY" to "GUY", "HK" to "HKG", "HM" to "HMD",
    "HN" to "HND", "HR" to "HRV", "HT" to "HTI", "HU" to "HUN", "ID" to "IDN", "IE" to "IRL",
    "IL" to "ISR", "IM" to "IMN", "IN" to "IND", "IO" to "IOT", "IQ" to "IRQ", "IR" to "IRN",
    "IS" to "ISL", "IT" to "ITA", "JE" to "JEY", "JM" to "JAM", "JO" to "JOR", "JP" to "JPN",
    "KE" to "KEN", "KG" to "KGZ", "KH" to "KHM", "KI" to "KIR", "KM" to "COM", "KN" to "KNA",
    "KP" to "PRK", "KR" to "KOR", "KW" to "KWT", "KY" to "CYM", "KZ" to "KAZ", "LA" to "LAO",
    "LB" to "LBN", "LC" to "LCA", "LI" to "LIE", "LK" to "LKA", "LR" to "LBR", "LS" to "LSO",
    "LT" to "LTU", "LU" to "LUX", "LV" to "LVA", "LY" to "LBY", "MA" to "MAR", "MC" to "MCO",
    "MD" to "MDA", "ME" to "MNE", "MF" to "MAF", "MG" to "MDG", "MH" to "MHL", "MK" to "MKD",
    "ML" to "MLI", "MM" to "MMR", "MN" to "MNG", "MO" to "MAC", "MP" to "MNP", "MQ" to "MTQ",
    "MR" to "MRT", "MS" to "MSR", "MT" to "MLT", "MU" to "MUS", "MV" to "MDV", "MW" to "MWI",
    "MX" to "MEX", "MY" to "MYS", "MZ" to "MOZ", "NA" to "NAM", "NC" to "NCL", "NE" to "NER",
    "NF" to "NFK", "NG" to "NGA", "NI" to "NIC", "NL" to "NLD", "NO" to "NOR", "NP" to "NPL",
    "NR" to "NRU", "NU" to "NIU", "NZ" to "NZL", "OM" to "OMN", "PA" to "PAN", "PE" to "PER",
    "PF" to "PYF", "PG" to "PNG", "PH" to "PHL", "PK" to "PAK", "PL" to "POL", "PM" to "SPM",
    "PN" to "PCN", "PR" to "PRI", "PS" to "PSE", "PT" to "PRT", "PW" to "PLW", "PY" to "PRY",
    "QA" to "QAT", "RE" to "REU", "RO" to "ROU", "RS" to "SRB", "RU" to "RUS", "RW" to "RWA",
    "SA" to "SAU", "SB" to "SLB", "SC" to "SYC", "SD" to "SDN", "SE" to "SWE", "SG" to "SGP",
    "SH" to "SHN", "SI" to "SVN", "SJ" to "SJM", "SK" to "SVK", "SL" to "SLE", "SM" to "SMR",
    "SN" to "SEN", "SO" to "SOM", "SR" to "SUR", "SS" to "SSD", "ST" to "STP", "SV" to "SLV",
    "SX" to "SXM", "SY" to "SYR", "SZ" to "SWZ", "TC" to "TCA", "TD" to "TCD", "TF" to "ATF",
    "TG" to "TGO", "TH" to "THA", "TJ" to "TJK", "TK" to "TKL", "TL" to "TLS", "TM" to "TKM",
    "TN" to "TUN", "TO" to "TON", "TR" to "TUR", "TT" to "TTO", "TV" to "TUV", "TW" to "TWN",
    "TZ" to "TZA", "UA" to "UKR", "UG" to "UGA", "UM" to "UMI", "US" to "USA", "UY" to "URY",
    "UZ" to "UZB", "VA" to "VAT", "VC" to "VCT", "VE" to "VEN", "VG" to "VGB", "VI" to "VIR",
    "VN" to "VNM", "VU" to "VUT", "WF" to "WLF", "WS" to "WSM", "YE" to "YEM", "YT" to "MYT",
    "ZA" to "ZAF", "ZM" to "ZMB", "ZW" to "ZWE",
)

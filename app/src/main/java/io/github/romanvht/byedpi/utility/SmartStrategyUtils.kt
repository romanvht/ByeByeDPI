package io.github.romanvht.byedpi.utility

import io.github.romanvht.byedpi.data.SiteResult
import io.github.romanvht.byedpi.data.StrategyResult

object SmartStrategyUtils {

    private val ttlRegex = Regex("""(?<=\s|^)-t\d+(?=\s|$)""")
    private val splitOneRegex = Regex("""(?<=\s|^)-s1(?=\s|$)""")
    private val oobOneRegex = Regex("""(?<=\s|^)-o1(?=\s|$)""")

    /**
     * 1. Безопасное расширение списка: сохраняет все оригинальные стратегии без изменений,
     * а мутации строит только по строгим границам токенов, чтобы не ломать синтаксис ciadpi.
     */
    fun expandStrategies(baseCommands: List<String>): List<String> {
        val result = LinkedHashSet<String>(baseCommands)

        for (cmd in baseCommands.take(20)) {
            // Если в стратегии уже есть -t<число>, безопасно пробуем альтернативные значения TTL (3 и 5)
            if (ttlRegex.containsMatchIn(cmd)) {
                result.add(ttlRegex.replace(cmd, "-t3"))
                result.add(ttlRegex.replace(cmd, "-t5"))
            }
            // Безопасно меняем только отдельно стоящий токен -s1 -> -s2 или -s1+s
            if (splitOneRegex.containsMatchIn(cmd)) {
                result.add(splitOneRegex.replace(cmd, "-s2"))
                result.add(splitOneRegex.replace(cmd, "-s1+s"))
            }
            // Безопасно меняем только отдельно стоящий токен -o1 -> -o2 или -o1+s
            if (oobOneRegex.containsMatchIn(cmd)) {
                result.add(oobOneRegex.replace(cmd, "-o2"))
                result.add(oobOneRegex.replace(cmd, "-o1+s"))
            }
        }
        return result.toList()
    }

    /**
     * 2. Логика SwByeDPI: собирает матрицу "домен -> лучшая стратегия" и склеивает
     * единую переносимую команду через -H:"..." и разделитель групп -An
     */
    fun buildCompositeStrategy(strategies: List<StrategyResult>): StrategyResult? {
        val completed = strategies.filter { it.isCompleted && it.successCount > 0 }
        if (completed.isEmpty()) return null

        val allSites = completed.flatMap { it.siteResults.map { sr -> sr.site } }.distinct()
        if (allSites.isEmpty()) return null

        val bestStrategyForSite = mutableMapOf<String, StrategyResult>()
        val siteBestResult = mutableMapOf<String, SiteResult>()

        for (site in allSites) {
            var bestStrat: StrategyResult? = null
            var bestRes: SiteResult? = null

            for (strat in completed) {
                val res = strat.siteResults.find { it.site == site } ?: continue
                if (res.successCount > 0) {
                    val isBetter = bestRes == null ||
                        res.successCount > bestRes.successCount ||
                        (res.successCount == bestRes.successCount && strat.successCount > (bestStrat?.successCount ?: 0))

                    if (isBetter) {
                        bestStrat = strat
                        bestRes = res
                    }
                }
            }

            if (bestStrat != null && bestRes != null) {
                bestStrategyForSite[site] = bestStrat
                siteBestResult[site] = bestRes
            }
        }

        if (bestStrategyForSite.isEmpty()) return null

        val groupedByCommand = bestStrategyForSite.entries.groupBy(
            keySelector = { it.value.command },
            valueTransform = { it.key }
        )

        if (groupedByCommand.size <= 1) return null

        val sortedGroups = groupedByCommand.entries.sortedByDescending { it.value.size }
        val commandParts = mutableListOf<String>()

        for ((cmd, sites) in sortedGroups.drop(1)) {
            val cleanDomains = sites.map { raw ->
                raw.removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
            }.distinct()

            commandParts.add("-H:\"${cleanDomains.joinToString(" ")}\" $cmd")
        }

        val fallbackCmd = sortedGroups.first().key
        val finalCommand = commandParts.joinToString(" -An ") + " -An $fallbackCmd"

        val totalPerSite = completed.first().siteResults.firstOrNull()?.totalCount ?: 1
        val mergedSiteResults = allSites.map { site ->
            siteBestResult[site] ?: SiteResult(site, 0, totalPerSite)
        }.toMutableList()

        return StrategyResult(
            command = finalCommand,
            successCount = mergedSiteResults.sumOf { it.successCount },
            totalRequests = mergedSiteResults.sumOf { it.totalCount },
            currentProgress = mergedSiteResults.sumOf { it.totalCount },
            isCompleted = true,
            siteResults = mergedSiteResults,
            isExpanded = true
        )
    }
}

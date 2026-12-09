package io.github.romanvht.byedpi.utility

import io.github.romanvht.byedpi.data.SiteResult
import io.github.romanvht.byedpi.data.StrategyResult

object SmartStrategyUtils {

    /**
     * 1. Расширяет базовый список стратегий вариациями (изменение TTL и позиции разрыва)
     */
    fun expandStrategies(baseCommands: List<String>): List<String> {
        val result = LinkedHashSet<String>(baseCommands)

        baseCommands.take(15).forEach { cmd ->
            if (!cmd.contains("-t") && !cmd.contains("--ttl")) {
                result.add("$cmd -t3")
                result.add("$cmd -t5")
            }
            if (cmd.contains("-s1")) {
                result.add(cmd.replace("-s1", "-s2"))
                result.add(cmd.replace("-s1", "-s1+s"))
            } else if (cmd.contains("-o1")) {
                result.add(cmd.replace("-o1", "-o2"))
                result.add(cmd.replace("-o1", "-o1+s"))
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

        // Если все сайты открылись одной стратегией, составная не нужна
        if (groupedByCommand.size <= 1) return null

        val sortedGroups = groupedByCommand.entries.sortedByDescending { it.value.size }
        val commandParts = mutableListOf<String>()

        // Для каждой группы доменов формируем блок: -H:"site1.com site2.com" <флаги>
        // (используем группы, кроме самой массовой, которая пойдет в конце как fallback для всех остальных сайтов)
        for ((cmd, sites) in sortedGroups.drop(1)) {
            val cleanDomains = sites.map { raw ->
                raw.removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
            }.distinct()

            commandParts.add("-H:\"${cleanDomains.joinToString(" ")}\" $cmd")
        }

        // Последний блок без -H работает для самой большой группы и всех остальных сайтов в интернете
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

$ErrorActionPreference = 'Stop'
$project = 'music-recommendations-check-' + [guid]::NewGuid().ToString('N').Substring(0, 12)

function Invoke-Compose {
    & docker compose -p $project @args
    if ($LASTEXITCODE -ne 0) {
        throw "Docker Compose exited with code $LASTEXITCODE."
    }
}

function Assert-ScenarioResult($scenario, $pythonResult, $javaResult, $titles) {
    $expected = $scenario.expected
    $pythonTracks = @($pythonResult.tracks)
    $javaTracks = @($javaResult.tracks)

    if ($pythonResult.status -cne $expected.status -or $javaResult.status -cne $expected.status -or
        $pythonTracks.Count -ne $expected.track_ids.Count -or $javaTracks.Count -ne $expected.track_ids.Count) {
        throw "$($scenario.name) returned an unexpected status or number of tracks."
    }

    $summary = for ($index = 0; $index -lt $expected.track_ids.Count; $index++) {
        $id = [long]$expected.track_ids[$index]
        $python = $pythonTracks[$index]
        $java = $javaTracks[$index]
        if ($python.id -ne $id -or $java.id -ne $id -or $python.title -cne $titles[$id] -or
            $java.title -cne $titles[$id] -or $python.score -ne $java.score) {
            throw "$($scenario.name) returned different data for position $($index + 1)."
        }

        if ($expected.status -eq 'STARTER') {
            $score = 0
        } else {
            $score = $expected.candidate_scores.PSObject.Properties[[string]$id].Value
        }
        if ($null -eq $score -or $python.score -ne $score) {
            throw "$($scenario.name) returned an unexpected score for track $id."
        }
        "$id($score)"
    }

    $tracks = $summary -join ', '
    if (!$tracks) { $tracks = '[]' }
    '{0} | {1} | {2}' -f $scenario.name, $expected.status, $tracks
}

$originalEncoding = [Console]::OutputEncoding
Push-Location -LiteralPath (Join-Path $PSScriptRoot '..')
try {
    [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $fixture = Get-Content -LiteralPath 'data/fixture.json' -Raw -Encoding UTF8 | ConvertFrom-Json
    $asOf = ([DateTimeOffset]$fixture.as_of).ToUniversalTime().ToString(
        "yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture
    )
    $titles = @{}
    foreach ($track in $fixture.tracks) {
        $titles[[long]$track.id] = $track.title
    }

    Invoke-Compose build python java | Out-Host
    Invoke-Compose run --rm -T init | Out-Host

    $number = 0
    foreach ($scenario in $fixture.scenarios) {
        $database = 'scenario_' + (++$number)
        Invoke-Compose exec -T db psql -X -U music_app -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $database TEMPLATE music_recommendations" | Out-Host
        Invoke-Compose run --no-deps --rm -T -e "PGDATABASE=$database" --entrypoint python python -m tests.prepare_scenario $scenario.name
        $userId = [string]$scenario.user_id
        $python = Invoke-Compose run --no-deps --rm -T -e "PGDATABASE=$database" python --user-id $userId --as-of $asOf | ConvertFrom-Json
        $java = Invoke-Compose run --no-deps --rm -T -e "PGDATABASE=$database" java --user-id $userId --as-of $asOf | ConvertFrom-Json
        Assert-ScenarioResult $scenario $python $java $titles
    }
    "Compared $number scenarios against the fixture and each other."
} finally {
    try {
        Invoke-Compose down --volumes | Out-Host
        foreach ($service in 'python', 'java') {
            $image = "${project}-${service}:latest"
            $imageId = & docker image ls --quiet $image
            if ($LASTEXITCODE -ne 0) { throw "Could not check temporary image $image." }
            if ($imageId) {
                & docker image rm $image | Out-Host
                if ($LASTEXITCODE -ne 0) { throw "Could not remove temporary image $image." }
            }
        }
    } finally {
        [Console]::OutputEncoding = $originalEncoding
        Pop-Location
    }
}

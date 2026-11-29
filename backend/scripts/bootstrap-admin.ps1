#requires -Version 5.1
# Delegates masked prompts and environment cleanup to the common local launcher.
& (Join-Path $PSScriptRoot 'start-local.ps1') -Mode bootstrap-admin @args

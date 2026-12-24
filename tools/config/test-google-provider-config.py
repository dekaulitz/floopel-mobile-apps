from pathlib import Path
import copy
import json
import os
import subprocess
import time

root = Path(__file__).resolve().parents[2]
work = root / ".gradle/google-provider-validation"
work.mkdir(parents=True, exist_ok=True)
sample = {
    "project_info": {"project_number": "111111111111", "project_id": "floopel-dev-fixture"},
    "client": [{
        "client_info": {"mobilesdk_app_id": "1:111111111111:android:abcdef1234567890",
                        "android_client_info": {"package_name": "com.floopel.traveler.dev"}},
        "oauth_client": [{"client_id": "111111111111-devfixture.apps.googleusercontent.com", "client_type": 3}],
        "api_key": [{"current_key": "AIza" + "D" * 35}],
    }],
    "configuration_version": "1",
}
production = copy.deepcopy(sample)
production["project_info"] = {"project_number": "222222222222", "project_id": "floopel-prod-fixture"}
production["client"][0]["client_info"] = {
    "mobilesdk_app_id": "1:222222222222:android:fedcba1234567890",
    "android_client_info": {"package_name": "com.floopel.traveler"},
}
production["client"][0]["oauth_client"][0]["client_id"] = "222222222222-prodfixture.apps.googleusercontent.com"
production["client"][0]["api_key"][0]["current_key"] = "AIza" + "P" * 35
fixtures = {"development": sample, "production": production}
bad_project = copy.deepcopy(sample)
bad_project["client"][0]["client_info"]["mobilesdk_app_id"] = "1:333333333333:android:abcdef"
fixtures["bad-project"] = bad_project
no_key = copy.deepcopy(sample)
no_key["client"][0]["api_key"] = []
fixtures["no-key"] = no_key
fixtures["service-account"] = {"type": "service_account", "private_key": "PRIVATE-CANARY-NOT-A-REAL-KEY"}
for name, document in fixtures.items():
    (work / (name + ".json")).write_text(json.dumps(document), encoding="utf-8")
(work / "malformed.json").write_text('{"private_key":"PRIVATE-CANARY-NOT-A-REAL-KEY",', encoding="utf-8")

base = {
    "floopelDevelopmentGoogleServicesJson": "",
    "floopelProductionGoogleServicesJson": "",
    "floopelDevelopmentGoogleServerClientId": "",
    "floopelProductionGoogleServerClientId": "",
    "floopelDevelopmentGoogleMapsApiKey": "",
    "floopelProductionGoogleMapsApiKey": "",
}
valid_dev = {
    "floopelDevelopmentGoogleServicesJson": str(work / "development.json"),
    "floopelDevelopmentGoogleServerClientId": sample["client"][0]["oauth_client"][0]["client_id"],
    "floopelDevelopmentGoogleMapsApiKey": "AIza" + "M" * 35,
}
valid_prod = {
    "floopelProductionGoogleServicesJson": str(work / "production.json"),
    "floopelProductionGoogleServerClientId": production["client"][0]["oauth_client"][0]["client_id"],
    "floopelProductionGoogleMapsApiKey": "AIza" + "N" * 35,
}
development_task = ":apps:android:traveler:validateDevelopmentDebugGoogleProviders"
production_task = ":apps:android:traveler:validateProductionDebugGoogleProviders"
cases = [
    ("api-only-development", development_task, {}, None),
    ("production-unconfigured", production_task, {}, "Production requires FLOOPEL_PRODUCTION_GOOGLE_SERVICES_JSON"),
    ("valid-development", development_task, valid_dev, None),
    ("valid-production", production_task, valid_prod, None),
    ("wrong-package", development_task, {**valid_dev, "floopelDevelopmentGoogleServicesJson": str(work / "production.json")}, "exactly one client"),
    ("server-credential", development_task, {"floopelDevelopmentGoogleServicesJson": str(work / "service-account.json")}, "must stay on the server"),
    ("malformed-json", development_task, {"floopelDevelopmentGoogleServicesJson": str(work / "malformed.json")}, "Invalid Firebase client JSON"),
    ("wrong-audience", development_task, {**valid_dev, "floopelDevelopmentGoogleServerClientId": valid_prod["floopelProductionGoogleServerClientId"]}, "must match a Web OAuth client"),
    ("wrong-app-project", development_task, {**valid_dev, "floopelDevelopmentGoogleServicesJson": str(work / "bad-project.json")}, "does not match its project number"),
    ("missing-api-key", development_task, {**valid_dev, "floopelDevelopmentGoogleServicesJson": str(work / "no-key.json")}, "Firebase client API key is missing"),
    ("missing-maps-production", production_task, {**valid_prod, "floopelProductionGoogleMapsApiKey": ""}, "Production requires FLOOPEL_PRODUCTION_GOOGLE_MAPS_API_KEY"),
    ("missing-web-production", production_task, {**valid_prod, "floopelProductionGoogleServerClientId": ""}, "Production requires FLOOPEL_PRODUCTION_GOOGLE_SERVER_CLIENT_ID"),
    ("no-other-environment-fallback", production_task, valid_dev, "Production requires FLOOPEL_PRODUCTION_GOOGLE_SERVICES_JSON"),
    ("invalid-maps-key", development_task, {"floopelDevelopmentGoogleMapsApiKey": "invalid spaces key"}, "Maps API key contains"),
]
env = os.environ.copy()
java_temp = str(Path.home() / ".gradle/floopel-java-tmp")
if os.name == "nt":
    Path(java_temp).mkdir(parents=True, exist_ok=True)
    env["JAVA_TOOL_OPTIONS"] = f"-Djava.io.tmpdir={java_temp} -Djdk.net.unixdomain.tmpdir={java_temp}"
results = []
for name, task, inputs, expected in cases:
    started = time.monotonic()
    properties = {**base, **inputs}
    wrapper = [str(root / "gradlew.bat")] if os.name == "nt" else ["sh", str(root / "gradlew")]
    args = [*wrapper, task, "--no-configuration-cache", "--no-parallel", "--max-workers=2", "--console=plain"]
    args += [f"-P{k}={v}" for k, v in properties.items()]
    result = subprocess.run(args, cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (work / (name + ".log")).write_text(result.stdout, encoding="utf-8")
    okay = (result.returncode == 0) if expected is None else result.returncode != 0 and expected in result.stdout
    okay = okay and "PRIVATE-CANARY-NOT-A-REAL-KEY" not in result.stdout
    results.append({"case": name, "pass": okay, "seconds": round(time.monotonic() - started, 2)})
    print(("PASS " if okay else "FAIL ") + name, flush=True)
    if not okay:
        print(result.stdout[-3500:], flush=True)
(work / "validation-results.json").write_text(json.dumps(results, indent=2), encoding="utf-8")
raise SystemExit(0 if all(r["pass"] for r in results) else 1)

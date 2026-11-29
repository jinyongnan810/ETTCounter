.PHONY: install build uninstall

install: build
	/Users/kin/Library/Android/sdk/platform-tools/adb install -r /Users/kin/Documents/GitHub/ETTCounter/android/app/build/outputs/apk/debug/app-debug.apk

build:
	export PATH="/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin:$PATH" && \
	export JAVA_HOME="/opt/homebrew/opt/openjdk@23/libexec/openjdk.jdk/Contents/Home" && \
	cd /Users/kin/Documents/GitHub/ETTCounter/android && ./gradlew assembleDebug

uninstall:
	/Users/kin/Library/Android/sdk/platform-tools/adb uninstall com.ettcounter.app

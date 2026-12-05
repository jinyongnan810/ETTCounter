# Xcode project configuration constants
PROJECT := ETTCounter.xcodeproj
SCHEME := ETTCounter
CONFIGURATION ?= Debug
BUNDLE_ID := com.kinn.ETTCounter
DERIVED_DATA_PATH ?= /tmp/ETTCounterBuild
APP_PATH := $(DERIVED_DATA_PATH)/Build/Products/$(CONFIGURATION)-iphoneos/$(SCHEME).app

# Default target device UDID ("the iPhone" - iPhone 16); override with DEVICE=<name|udid> or DEVICE="" to auto-detect
DEVICE ?= 00008140-000E23DE02C1801C

# Shared shell helper to resolve DEVICE_ID from $(DEVICE) or the first connected/available physical iOS device
define RESOLVE_DEVICE
DEVICE_ID="$(DEVICE)"; \
if [ -n "$$DEVICE_ID" ]; then \
	RESOLVED=$$(xcrun devicectl list devices -s "$$DEVICE_ID" \
		--filter "Platform == 'iOS' AND Reality == 'physical'" \
		--columns Identifier --hide-default-columns --hide-headers | awk 'NR==1 {print $$1}'); \
	if [ -n "$$RESOLVED" ]; then DEVICE_ID="$$RESOLVED"; fi; \
else \
	DEVICE_ID=$$(xcrun devicectl list devices \
		--filter "Platform == 'iOS' AND Reality == 'physical' AND State == 'connected'" \
		--columns Identifier --hide-default-columns --hide-headers | awk 'NR==1 {print $$1}'); \
	if [ -z "$$DEVICE_ID" ]; then \
		DEVICE_ID=$$(xcrun devicectl list devices \
			--filter "Platform == 'iOS' AND Reality == 'physical' AND State BEGINSWITH 'available'" \
			--columns Identifier --hide-default-columns --hide-headers | awk 'NR==1 {print $$1}'); \
	fi; \
fi; \
if [ -z "$$DEVICE_ID" ]; then \
	echo "Error: No connected physical iOS device found. Connect your iPhone or pass DEVICE=<name|udid>." >&2; \
	exit 1; \
fi
endef

.PHONY: lint build-device install launch run clean

# Format and lint Swift source files
lint:
	swiftformat . --exclude Pods,Generated

# Build the iOS app bundle for a connected physical iOS device
build-device:
	@$(RESOLVE_DEVICE); \
	echo "Building $(SCHEME) ($(CONFIGURATION)) for device $$DEVICE_ID..."; \
	xcodebuild \
		-project $(PROJECT) \
		-scheme $(SCHEME) \
		-configuration $(CONFIGURATION) \
		-destination "id=$$DEVICE_ID" \
		-derivedDataPath $(DERIVED_DATA_PATH) \
		-allowProvisioningUpdates \
		build

# Build and install the iOS app onto a connected physical iPhone without launching Xcode
install: build-device
	@$(RESOLVE_DEVICE); \
	echo "Installing $(APP_PATH) to device $$DEVICE_ID..."; \
	xcrun devicectl device install app --device "$$DEVICE_ID" "$(APP_PATH)"

# Launch the installed iOS app on a connected physical iPhone
launch:
	@$(RESOLVE_DEVICE); \
	echo "Launching $(BUNDLE_ID) on device $$DEVICE_ID..."; \
	xcrun devicectl device process launch --device "$$DEVICE_ID" "$(BUNDLE_ID)"

# Build, install, and launch the iOS app on a connected physical iPhone
run: install launch

# Remove the CLI derived data build directory
clean:
	rm -rf "$(DERIVED_DATA_PATH)"

package com.ettcounter.app

import com.ettcounter.common.CommonEttCounterApplication

// Android phone/tablet/foldable Application class syncing logs from a user-configured Meta Quest LAN IP.
class EttCounterApplication : CommonEttCounterApplication(requiresRemoteQuestHost = true)

package com.ettcounter.app

import com.ettcounter.common.CommonEttCounterApplication

// Meta Quest Application class syncing logs from Eleven Table Tennis on localhost port 8090.
class EttCounterApplication : CommonEttCounterApplication(requiresRemoteQuestHost = false)

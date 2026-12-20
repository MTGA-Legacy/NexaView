package com.mtga.legacy.nexaview.feature.my

import com.mtga.legacy.nexaview.core.ui.TabContentFocusTarget
import com.mtga.legacy.nexaview.core.ui.TabContentSwitchFocusHost

interface MyTabContentSwitchFocusHost : TabContentSwitchFocusHost {
    fun requestFocusCurrentPageFirstItemFromContentSwitch(): Boolean

    override fun requestFocusCurrentPagePrimaryItemFromContentSwitch(): Boolean = requestFocusCurrentPageFirstItemFromContentSwitch()
}

interface MyTabSwitchFocusTarget : TabContentFocusTarget {
    fun requestFocusFirstItemFromTabSwitch(): Boolean

    override fun requestFocusPrimaryItemFromTab(): Boolean = requestFocusFirstItemFromTabSwitch()

    override fun requestFocusPrimaryItemFromContentSwitch(): Boolean = requestFocusFirstItemFromTabSwitch()
}

package com.marco.nuvoxtube

import android.content.Context
import com.marco.nuvox.data.AndroidSessionStorage
import com.marco.nuvox.data.SessionStorage

class TubeSessionStorage(context: Context) : SessionStorage by AndroidSessionStorage(context)

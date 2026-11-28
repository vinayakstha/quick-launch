# QuickLaunch has no reflection, no serialization and no third-party code.
# AGP keeps the manifest components automatically, so nothing has to be kept here.
# These two lines only trim the stack-trace metadata R8 would otherwise carry.
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

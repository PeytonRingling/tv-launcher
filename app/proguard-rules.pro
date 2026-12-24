# R8 shrinks and optimises the release build but doesn't rename anything: the repo is public, so renaming hides nothing, and
# exception class names (launcher health, update errors) and stack traces stay readable without a mapping file.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

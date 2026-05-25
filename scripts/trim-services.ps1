# Trim cross-domain files from microservice modules
$ErrorActionPreference = "SilentlyContinue"

function Remove-Paths($base, $patterns) {
    foreach ($p in $patterns) {
        $full = Join-Path $base $p
        if (Test-Path $full) {
            Remove-Item -Recurse -Force $full
            Write-Host "Removed: $full"
        }
    }
}

$userBase = "J:\CBLFreeProject\hmdp\hmdp-user-service\src\main\java\com\hmdp"
Remove-Paths $userBase @(
    "bloom",
    "config\BloomFilterProperties.java",
    "config\BloomFilterRebuildScheduler.java",
    "config\CacheWarmupRunner.java",
    "config\OrderExpireScheduler.java",
    "config\RedissonConfig.java",
    "dto\BloomFilterStatusVO.java",
    "dto\MerchantShopVO.java",
    "dto\VerifyOrderDTO.java",
    "service\IShopService.java",
    "service\IShopTypeService.java",
    "service\IBlogService.java",
    "service\IBlogCommentsService.java",
    "service\IFollowService.java",
    "service\IVoucherService.java",
    "service\IVoucherOrderService.java",
    "service\ISeckillVoucherService.java",
    "service\INotifyService.java",
    "service\ISearchService.java",
    "utils\LoginInterceptor.java",
    "utils\RefreshTokenInterceptor.java",
    "utils\UvHelper.java",
    "utils\CacheClient.java",
    "utils\RedisData.java",
    "utils\ILock.java"
)

$shopBase = "J:\CBLFreeProject\hmdp\hmdp-shop-service\src\main\java\com\hmdp"
Remove-Paths $shopBase @(
    "config\OrderExpireScheduler.java",
    "config\RedissonConfig.java",
    "dto\VerifyOrderDTO.java",
    "service\IBlogService.java",
    "service\IBlogCommentsService.java",
    "service\IFollowService.java",
    "service\IVoucherService.java",
    "service\IVoucherOrderService.java",
    "service\ISeckillVoucherService.java",
    "service\INotifyService.java",
    "service\ISearchService.java",
    "service\IUserService.java",
    "service\IUserInfoService.java",
    "service\impl\AliyunSmsSender.java",
    "service\impl\MockSmsSender.java",
    "service\SmsSender.java",
    "service\AuthTokenService.java",
    "dto\RefreshTokenDTO.java",
    "dto\SignStatusVO.java",
    "dto\UserInfoUpdateDTO.java",
    "utils\LoginInterceptor.java",
    "utils\RefreshTokenInterceptor.java",
    "config\UploadProperties.java",
    "utils\CacheClient.java",
    "utils\RedisData.java",
    "utils\ILock.java"
)

$voucherBase = "J:\CBLFreeProject\hmdp\hmdp-voucher-service\src\main\java\com\hmdp"
Remove-Paths $voucherBase @(
    "config\RedissonConfig.java",
    "service\IBlogService.java",
    "service\IBlogCommentsService.java",
    "service\IFollowService.java",
    "service\IShopService.java",
    "service\IShopTypeService.java",
    "service\INotifyService.java",
    "service\ISearchService.java",
    "service\IUserService.java",
    "service\IUserInfoService.java",
    "service\impl\AliyunSmsSender.java",
    "service\impl\MockSmsSender.java",
    "service\SmsSender.java",
    "service\AuthTokenService.java",
    "dto\RefreshTokenDTO.java",
    "dto\SignStatusVO.java",
    "dto\UserInfoUpdateDTO.java",
    "utils\LoginInterceptor.java",
    "utils\RefreshTokenInterceptor.java",
    "utils\UvHelper.java",
    "config\UploadProperties.java",
    "config\CacheWarmupRunner.java",
    "utils\CacheClient.java",
    "utils\RedisData.java",
    "utils\ILock.java"
)

$socialBase = "J:\CBLFreeProject\hmdp\hmdp-social-service\src\main\java\com\hmdp"
Remove-Paths $socialBase @(
    "config\OrderExpireScheduler.java",
    "config\CacheWarmupRunner.java",
    "config\RedissonConfig.java",
    "dto\VerifyOrderDTO.java",
    "dto\MerchantShopVO.java",
    "service\IVoucherService.java",
    "service\IVoucherOrderService.java",
    "service\ISeckillVoucherService.java",
    "service\IShopService.java",
    "service\IShopTypeService.java",
    "service\ISearchService.java",
    "service\IUserService.java",
    "service\IUserInfoService.java",
    "service\impl\AliyunSmsSender.java",
    "service\impl\MockSmsSender.java",
    "service\SmsSender.java",
    "service\AuthTokenService.java",
    "dto\RefreshTokenDTO.java",
    "dto\SignStatusVO.java",
    "dto\UserInfoUpdateDTO.java",
    "utils\LoginInterceptor.java",
    "utils\RefreshTokenInterceptor.java",
    "entity\User.java",
    "utils\CacheClient.java",
    "utils\RedisData.java",
    "utils\ILock.java"
)

$searchBase = "J:\CBLFreeProject\hmdp\hmdp-search-service\src\main\java\com\hmdp"
Remove-Paths $searchBase @(
    "config\MybatisConfig.java",
    "config\RedissonConfig.java",
    "config\MetricsConfig.java",
    "config\UploadProperties.java",
    "service\IBlogService.java",
    "service\IBlogCommentsService.java",
    "service\IFollowService.java",
    "service\IVoucherService.java",
    "service\IVoucherOrderService.java",
    "service\ISeckillVoucherService.java",
    "service\IShopService.java",
    "service\IShopTypeService.java",
    "service\INotifyService.java",
    "service\IUserService.java",
    "service\IUserInfoService.java",
    "service\impl\AliyunSmsSender.java",
    "service\impl\MockSmsSender.java",
    "service\SmsSender.java",
    "service\AuthTokenService.java",
    "dto\RefreshTokenDTO.java",
    "dto\SignStatusVO.java",
    "dto\MerchantShopVO.java",
    "dto\VerifyOrderDTO.java",
    "dto\ScrollResult.java",
    "utils\LoginInterceptor.java",
    "utils\RefreshTokenInterceptor.java",
    "utils\CacheClient.java",
    "utils\RedisConstants.java",
    "utils\RateLimitHelper.java",
    "utils\RedisIdWorker.java",
    "utils\RedisData.java",
    "utils\RegexPatterns.java",
    "utils\RegexUtils.java",
    "utils\ILock.java",
    "utils\VisitorKeys.java",
    "utils\UvHelper.java"
)

Write-Host "Cleanup done."

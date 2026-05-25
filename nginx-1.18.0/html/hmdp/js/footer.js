Vue.component("footBar", {
  template: `
    <div class="foot">
      <div class="foot-box" :class="{active: activeBtn === 1}" @click="toPage(1)">
        <div class="foot-view"><i class="el-icon-s-home"></i></div>
        <div class="foot-text">首页</div>
      </div>
      <div class="foot-box" :class="{active: activeBtn === 2}" @click="toPage(2)">
        <div class="foot-view"><i class="el-icon-map-location"></i></div>
        <div class="foot-text">地图</div>
      </div>
      <div class="foot-box foot-box--publish" @click="toPage(0)">
        <img class="add-btn" src="/imgs/add.png" alt="发布">
      </div>
      <div class="foot-box" :class="{active: activeBtn === 3}" @click="toPage(3)">
        <div class="foot-view"><i class="el-icon-chat-dot-round"></i><span v-if="unread > 0" class="foot-badge">{{unread > 99 ? '99+' : unread}}</span></div>
        <div class="foot-text">消息</div>
      </div>
      <div class="foot-box" :class="{active: activeBtn === 4}" @click="toPage(4)">
        <div class="foot-view"><i class="el-icon-user"></i></div>
        <div class="foot-text">我的</div>
      </div>
    </div>
  `,
  props: ['activeBtn'],
  data() {
    return { unread: 0 };
  },
  mounted() {
    if (sessionStorage.getItem("token")) {
      this.refreshUnread();
      this._unreadTimer = setInterval(() => this.refreshUnread(), 30000);
    }
  },
  beforeDestroy() {
    if (this._unreadTimer) clearInterval(this._unreadTimer);
  },
  methods: {
    refreshUnread() {
      axios.get("/notify/unread").then(({data}) => { this.unread = data || 0; }).catch(() => {});
    },
    toPage(i) {
      if (i === 0) {
        location.href = "/blog-edit.html"
      } else if (i === 1) {
        location.href = "/"
      } else if (i === 2) {
        location.href = "/map.html"
      } else if (i === 3) {
        location.href = "/message.html"
      } else if (i === 4) {
        location.href = "/info.html"
      }
    }
  }
})
